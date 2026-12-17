package com.auth0.universalcomponents.feature.mfachallenge.data.repository

import com.auth0.android.embedded.EmbeddedAuthError
import com.auth0.android.embedded.EmbeddedAuthError.InsufficientAuthorization.Reason
import com.auth0.android.embedded.EmbeddedAuthException
import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.OtpChannel
import com.auth0.android.embedded.authorize.OtpType
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.universalcomponents.data.embeddedauth.EmbeddedAuthSteps
import com.auth0.universalcomponents.data.embeddedauth.INVALID_CODE_REASONS
import com.auth0.universalcomponents.data.embeddedauth.StepAnswer
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.data.mapper.mfaError
import com.auth0.universalcomponents.feature.mfachallenge.data.mapper.toMfaFactors
import com.auth0.universalcomponents.feature.mfachallenge.data.mapper.ways
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.CodeStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentRefusal
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentSent
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.PushStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.auth0.universalcomponents.utils.logging.Logger

/**
 * The second factor against the SDK. [steps] must be the first factor's: its client holds the session MFA continues.
 */
internal class MfaRepositoryImpl(private val steps: EmbeddedAuthSteps) : MfaRepository {

    override suspend fun sendPush(factor: MfaFactor.Push): Result<PushStatus.Pending, MfaError> =
        when (val sent = steps.run { challengePush(factor.index) }) {
            // The push is out once the server asks for its approval to be checked.
            is StepAnswer.Next -> sent.verifyOob()
                ?.let { Result.Success(PushStatus.Pending(it.pollInMs.toLong(), canResend = sent.offersPush)) }
                ?: unexpected("The push was sent without a way to check it")
            is StepAnswer.Failed -> Result.Error(sent.mfaError)
            is StepAnswer.Done -> unexpected("Sending a push signed in")
        }

    override suspend fun checkPushStatus(): Result<PushStatus, MfaError> =
        when (val checked = steps.run { verifyOob() }) {
            is StepAnswer.Done -> Result.Success(PushStatus.Approved(checked.value))
            is StepAnswer.Next -> when {
                // Not an error: the user just hasn't answered yet. A pending answer always carries the next check, so
                // an answer that still has one is pending whatever its reason: the SDK reads any reason it doesn't
                // know as "none". Logged at debug level so the polling can be traced.
                checked.isStillWaiting -> {
                    Logger.d(TAG, "Push not answered yet (${checked.reason})")
                    Result.Success(
                        PushStatus.Pending(
                            retryInMs = checked.verifyOob()?.pollInMs?.toLong(),
                            canResend = checked.offersPush,
                            isSlowDown = checked.reason == Reason.SLOW_DOWN,
                        ),
                    )
                }

                // Approved, and the policy asks for another factor: the answer carries the next round's menu.
                checked.reason == Reason.NONE -> {
                    Logger.i(TAG, "Push approved; the server asks for another factor")
                    Result.Success(PushStatus.AnotherFactor(checked.actions.toMfaFactors()))
                }

                // No code is sent with a push check, so a wrong-code answer can't be for us.
                else -> unexpected("A push check was answered as a wrong code")
            }

            is StepAnswer.Failed -> if (checked.isRejected) {
                Logger.i(TAG, "Push denied by the user")
                Result.Success(PushStatus.Rejected(checked.error))
            } else {
                Result.Error(checked.mfaError)
            }
        }

    /** The server says the user denied the push: an answer to the check, not a failure of it. */
    private val StepAnswer.Failed.isRejected: Boolean
        get() = (error as? EmbeddedAuthException)?.error == EmbeddedAuthError.AuthorizationRejected

    override suspend fun sendPhoneCode(factor: MfaFactor.Phone): Result<Boolean, MfaError> =
        steps.run { challengePhone(factor.index, factor.delivery) }.toCodeSent(PHONE_CHANNELS) { actions ->
            // This phone, this way: another phone, or this one by another way, is not the code just sent.
            actions.any { it is NextAction.ChallengePhone && it.index == factor.index && factor.delivery in it.ways }
        }

    override suspend fun sendEmailCode(factor: MfaFactor.Email): Result<Boolean, MfaError> =
        steps.run { challengeEmail(factor.index) }.toCodeSent(EMAIL_CHANNELS) { actions ->
            actions.any { it is NextAction.ChallengeEmail && it.index == factor.index }
        }

    /**
     * The code is out once the server asks for it to be verified on one of [channels]. A user with an authenticator app
     * is asked for its code in every answer, so a request to verify on any other channel says nothing about this code.
     * [offersAgain] reads from the answer's menu whether the server still offers to send it again, which differs for a
     * phone and an email address.
     */
    private fun StepAnswer<Void?>.toCodeSent(
        channels: Set<OtpChannel>,
        offersAgain: (List<NextAction>) -> Boolean,
    ): Result<Boolean, MfaError> = when (this) {
        is StepAnswer.Next ->
            if (actions.any { it is NextAction.VerifyOtp && it.channel in channels }) {
                Result.Success(offersAgain(actions))
            } else {
                unexpected("The code was sent without a way to verify it")
            }
        is StepAnswer.Failed -> Result.Error(mfaError)
        is StepAnswer.Done -> unexpected("Sending a code signed in")
    }

    override suspend fun verifyCode(factor: MfaFactor.Code, code: String): Result<CodeStatus, MfaError> =
        when (factor) {
            MfaFactor.RecoveryCode -> verifyRecoveryCode(code)
            // A code the server sent is out-of-band, and the one an authenticator app shows is time-based.
            is MfaFactor.Phone, is MfaFactor.Email -> verifyOtp(code, OtpType.OOB)
            is MfaFactor.EnrolledPhone -> verifyEnrolledPhone(code)
            MfaFactor.AuthenticatorApp -> verifyOtp(code, OtpType.TOTP)
        }

    private suspend fun verifyOtp(code: String, type: OtpType): Result<CodeStatus, MfaError> =
        when (val verified = steps.run { verifyOtp(code, type) }) {
            is StepAnswer.Done -> Result.Success(CodeStatus.Verified(verified.value))
            is StepAnswer.Next -> when {
                // A wrong code answers "not finished yet" like a further step does; only its reason tells them apart.
                verified.reason in INVALID_CODE_REASONS -> Result.Success(CodeStatus.WrongCode)

                // The code passed, and the policy asks for another factor: the answer carries the next round's menu.
                verified.reason == Reason.NONE -> {
                    Logger.i(TAG, "Code accepted; the server asks for another factor")
                    Result.Success(CodeStatus.AnotherFactor(verified.actions.toMfaFactors()))
                }

                else -> unexpected("A code was answered with ${verified.reason}")
            }

            is StepAnswer.Failed -> Result.Error(verified.mfaError)
        }

    /**
     * A right recovery code never signs in: the server uses it up and answers "confirm the new one", so the answer that
     * carries a new code is the success, and is read first. A wrong code answers "not finished yet" with its reason.
     */
    private suspend fun verifyRecoveryCode(code: String): Result<CodeStatus, MfaError> =
        when (val verified = steps.run { verifyRecoveryCode(code) }) {
            is StepAnswer.Next -> {
                val rotated = verified.actions.firstNotNullOfOrNull { it as? NextAction.ConfirmRecoveryCode }
                when {
                    rotated != null -> Result.Success(CodeStatus.Rotated(rotated.newCode))
                    verified.reason in INVALID_CODE_REASONS -> Result.Success(CodeStatus.WrongCode)
                    else -> unexpected("A recovery code was answered with ${verified.reason}")
                }
            }

            is StepAnswer.Done -> unexpected("A recovery code was accepted without a new one to save")
            is StepAnswer.Failed -> Result.Error(verified.mfaError)
        }

    override suspend fun confirmRecoveryCode(): Result<CodeStatus, MfaError> =
        when (val confirmed = steps.run { confirmRecoveryCode() }) {
            is StepAnswer.Done -> Result.Success(CodeStatus.Verified(confirmed.value))
            // Confirmed, and the policy asks for another factor: the answer carries the next round's menu.
            is StepAnswer.Next ->
                if (confirmed.reason == Reason.NONE) {
                    Logger.i(TAG, "Recovery code confirmed; the server asks for another factor")
                    Result.Success(CodeStatus.AnotherFactor(confirmed.actions.toMfaFactors()))
                } else {
                    unexpected("A recovery code was confirmed with ${confirmed.reason}")
                }

            is StepAnswer.Failed -> Result.Error(confirmed.mfaError)
        }

    override suspend fun enrollPhone(number: String): Result<EnrollmentSent, MfaError> =
        when (val sent = steps.run { enrollPhone(number, PhoneDeliveryMethod.TEXT) }) {
            // Read from the reason, not the server's words: each refusal has its own.
            is StepAnswer.Next -> when (sent.reason) {
                Reason.INVALID_PHONE -> Result.Success(EnrollmentSent.Refused(EnrollmentRefusal.InvalidPhone))
                Reason.TOO_MANY_REQUESTS -> Result.Success(EnrollmentSent.Refused(EnrollmentRefusal.TooManyRequests))
                else -> sent.actions.filterIsInstance<NextAction.VerifyOtp>().firstOrNull { it.channel in PHONE_CHANNELS }
                    ?.let { Result.Success(EnrollmentSent.Sent(it.identifier.orEmpty())) }
                    ?: unexpected("A phone was set up without asking for its code")
            }

            is StepAnswer.Failed -> Result.Error(sent.mfaError)
            is StepAnswer.Done -> unexpected("Setting up a phone signed in")
        }

    /**
     * The code that sets a phone up is checked like a challenge's: it signs the user in, is wrong, or has run out (the
     * server then says the set-up expired, and a new code asks for it again). Once it is right, the server asks for a
     * recovery code when the user has none, and that is then the only step; otherwise it signs in.
     */
    private suspend fun verifyEnrolledPhone(code: String): Result<CodeStatus, MfaError> =
        when (val verified = steps.run { verifyOtp(code, OtpType.OOB) }) {
            is StepAnswer.Done -> Result.Success(CodeStatus.Verified(verified.value))
            is StepAnswer.Next -> when {
                verified.reason in INVALID_CODE_REASONS -> Result.Success(CodeStatus.WrongCode)
                verified.reason == Reason.ENROLLMENT_EXPIRED -> Result.Error(MfaError.TokenExpired())
                verified.actions.any { it is NextAction.EnrollRecoveryCode } ->
                    Result.Success(CodeStatus.RecoveryCodeNext)
                else -> unexpected("A set-up code was answered with ${verified.reason}")
            }

            is StepAnswer.Failed -> Result.Error(verified.mfaError)
        }

    override suspend fun enrollRecoveryCode(): Result<String, MfaError> =
        when (val fetched = steps.run { enrollRecoveryCode() }) {
            is StepAnswer.Next ->
                fetched.actions.firstNotNullOfOrNull { it as? NextAction.ConfirmRecoveryCode }
                    ?.let { Result.Success(it.newCode) }
                    ?: unexpected("A recovery code was asked for and none came")

            is StepAnswer.Failed -> Result.Error(fetched.mfaError)
            is StepAnswer.Done -> unexpected("Asking for a recovery code signed in")
        }

    /** The "check the push" step the server offered, with the wait it wants before the next check. */
    private fun StepAnswer.Next.verifyOob(): NextAction.VerifyOob? =
        actions.firstNotNullOfOrNull { it as? NextAction.VerifyOob }

    private val StepAnswer.Next.isStillWaiting: Boolean
        get() = reason == Reason.AUTHORIZATION_PENDING || reason == Reason.SLOW_DOWN ||
            (reason == Reason.NONE && verifyOob() != null)

    /** Every answer says again whether the push may be sent again: the server stops offering it at its limit. */
    private val StepAnswer.Next.offersPush: Boolean
        get() = actions.any { it is NextAction.ChallengePush }

    private fun unexpected(message: String): Result<Nothing, MfaError> {
        Logger.w(TAG, message)
        return Result.Error(MfaError.Unexpected())
    }

    private companion object {
        private const val TAG = "MfaRepository"

        /** Where the server asks for the code it sent to a phone, whether it was texted or spoken. */
        val PHONE_CHANNELS = setOf(OtpChannel.SMS, OtpChannel.VOICE)

        /** Where the server asks for the code it sent to an email address. */
        val EMAIL_CHANNELS = setOf(OtpChannel.EMAIL)
    }
}
