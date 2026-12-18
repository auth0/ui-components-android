package com.auth0.universalcomponents.feature.embedded.signup.data.repository

import com.auth0.android.embedded.EmbeddedAuthClient
import com.auth0.android.embedded.EmbeddedAuthError
import com.auth0.android.embedded.EmbeddedAuthError.InsufficientAuthorization.Reason
import com.auth0.android.embedded.EmbeddedAuthException
import com.auth0.android.embedded.authorize.EmbeddedCapability
import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.OtpType
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.embedded.passkey.PasskeyRegistration
import com.auth0.android.request.Request
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.data.embeddedauth.EmbeddedAuthSteps
import com.auth0.universalcomponents.data.embeddedauth.StepAnswer
import com.auth0.universalcomponents.domain.network.EmptyResult
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.embedded.signup.data.mapper.capabilities
import com.auth0.universalcomponents.feature.embedded.signup.data.mapper.identifierType
import com.auth0.universalcomponents.feature.embedded.signup.data.mapper.toSignupFailure
import com.auth0.universalcomponents.feature.embedded.signup.data.mapper.toSignupMenu
import com.auth0.universalcomponents.feature.embedded.signup.data.mapper.toSignupOffer
import com.auth0.universalcomponents.feature.embedded.signup.data.mapper.toSignupPasskeyOffer
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupFailure
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupOpened
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.auth0.universalcomponents.feature.embedded.signup.domain.repository.EmbeddedSignupRepository
import com.auth0.universalcomponents.feature.mfachallenge.data.mapper.toEnrollmentOptions
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.auth0.universalcomponents.utils.logging.Logger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A sign-up against the SDK: authorize → signup → identify → challengeEmail or challengePhone → verifyOtp →
 * confirmSignup. Every step before the last answers with `insufficient_authorization` and the next actions to take,
 * which is read as the menu.
 * [steps] holds a client of its own, because a sign-up is a session of its own and must not touch the login's.
 * [connection] is fixed for the whole flow; opening again starts a new session with it. [mfa] runs the set-up of a second
 * factor, when the tenant asks a new account for one: it is built on the same [steps], so it carries on the same session.
 * [offersPasskey] is whether the app lets the account be created with a passkey; without it the server's offer is never read.
 */
internal class EmbeddedSignupRepositoryImpl(
    private val steps: EmbeddedAuthSteps,
    private val connection: String,
    private val mfa: MfaRepository,
    private val offersPasskey: Boolean = false,
) : EmbeddedSignupRepository {

    /** One call from the screens at a time, from its first SDK step to its last. A public function never calls another. */
    private val oneAtATime = Mutex()

    /** What the sign-up being run asks for, so each menu asks for the required kinds first. Only under [oneAtATime]. */
    private var roles = SignupRoles(required = emptyList())

    /**
     * The SDK has ended its session, so the next step would find none: it does so on every failure but a continuation or
     * a network error, and the server may drop it on a server error. Set by a failure that ends the sign-up, and by
     * opening until the new one is open. [identifyAs] then opens a new sign-up first, as it must after a code timed out
     * and the user chose Edit. Read and set only under [oneAtATime].
     */
    private var sessionEnded = false

    override suspend fun open(): Result<SignupOpened, SignupFailure> = oneAtATime.withLock { openSignup() }

    override suspend fun identify(
        identifier: SignupIdentifier,
        startsOver: Boolean,
    ): Result<SignupChallenge, SignupFailure> = oneAtATime.withLock {
        if (startsOver) sessionEnded = true
        identifyAs(identifier)
    }

    override suspend fun sendCode(
        challenge: SignupChallenge,
        delivery: PhoneDeliveryMethod?,
    ): EmptyResult<SignupFailure> = oneAtATime.withLock { sendTo(challenge, delivery) }

    override suspend fun replaceExpiredCode(
        identifier: SignupIdentifier,
        delivery: PhoneDeliveryMethod?,
    ): Result<SignupChallenge, SignupFailure> = oneAtATime.withLock {
        // The server ended the sign-up with the code, so a new one starts it over for the same identifier.
        val opened = openSignup()
        if (opened is Result.Error) return@withLock opened
        val challenge = when (val identified = identifyAs(identifier)) {
            is Result.Error -> return@withLock identified
            is Result.Success -> identified.data
        }
        when (val sent = sendTo(challenge, delivery)) {
            is Result.Error -> sent
            is Result.Success -> Result.Success(challenge)
        }
    }

    override suspend fun verify(code: String): Result<SignupProgress, SignupFailure> = oneAtATime.withLock {
        when (val answer = steps.run { verifyOtp(code, OtpType.OOB) }) {
            // Credentials here mean the identifier already had an account: the server signed that user in.
            is StepAnswer.Done -> Result.Success(SignupProgress.SignedIn(answer.value))
            is StepAnswer.Next -> answer.toSignupFailure()?.let(::failed)
                ?: answer.setUpAfterVerify()
                ?: Result.Success(
                    SignupProgress.Continue(answer.actions.toSignupMenu(roles.required, offersPasskey).next),
                )

            is StepAnswer.Failed -> failed(answer.toSignupFailure())
        }
    }

    override suspend fun createAccount(password: String?): Result<Credentials, SignupFailure> = oneAtATime.withLock {
        when (val answer = steps.run { confirmSignup(password) }) {
            is StepAnswer.Done -> Result.Success(answer.value)
            // Anything but a failure of its own means the tenant wants more than a sign-up gives (a second factor,
            // say). Sending the confirmation again would get the same answer.
            is StepAnswer.Next -> answer.toSignupFailure()?.let(::failed) ?: answer.moreSteps()
            is StepAnswer.Failed -> failed(answer.toSignupFailure())
        }
    }

    override suspend fun createAccountWithPasskey(registrationJson: String): Result<Credentials, SignupFailure> =
        oneAtATime.withLock {
            when (val answer = steps.run { confirmSignup(PasskeyRegistration(registrationJson)) }) {
                is StepAnswer.Done -> Result.Success(answer.value)
                is StepAnswer.Next -> answer.toPasskeyFailure()?.let { failure ->
                    failed(failure, PASSKEY_REJECTED_HINT.takeIf { failure.error is SignupError.PasskeyRejected })
                } ?: answer.moreSteps()

                is StepAnswer.Failed -> failed(answer.toPasskeyFailure())
            }
        }

    override fun mfaRepository(): MfaRepository = mfa

    // The steps below run under [oneAtATime], held by the public function that called them.

    /**
     * What an answer with no failure of its own asks for once the account is made: a factor to set up, which MFA runs on
     * this session, or else more than a sign-up gives.
     */
    private fun StepAnswer.Next.moreSteps(): Result.Error<SignupFailure> {
        val options = actions.toEnrollmentOptions()
        return if (options.isEmpty()) failed(SignupFailure(SignupError.MoreStepsRequired)) else setUpRequired(options)
    }

    /**
     * A code that is accepted for an account that already exists, and that the tenant will not sign in until it has a second
     * factor: the answer asks for one to be set up and for nothing a sign-up gives. Null for any other answer, so a
     * sign-up that goes on never hands over before its account exists.
     */
    private fun StepAnswer.Next.setUpAfterVerify(): Result.Error<SignupFailure>? {
        val options = actions.toEnrollmentOptions()
        val hasNothingElseToDo = actions.toSignupMenu(roles.required, offersPasskey).next is SignupNext.NothingToDo
        return if (options.isNotEmpty() && hasNothingElseToDo) setUpRequired(options) else null
    }

    /**
     * A set-up to run is no failure: the session carries on in MFA, so it is only noted, and the session is not marked
     * ended. It is still handed over as an error, as the account is not signed in yet.
     */
    private fun setUpRequired(options: List<EnrollmentOption>): Result.Error<SignupFailure> {
        Logger.d(TAG, "The account is made; the tenant asks for a second factor to be set up")
        return Result.Error(SignupFailure(SignupError.SetUpRequired(options)))
    }

    /**
     * What the server's "not finished yet" says about a passkey: a refusal comes with the new offer, if it made one;
     * anything else is read as for a password. Null for an answer with no failure of its own, which wants more than a
     * sign-up gives ([moreSteps]).
     */
    private fun StepAnswer.Next.toPasskeyFailure(): SignupFailure? {
        if (reason != Reason.PASSKEY_REGISTRATION_FAILED) return toSignupFailure()
        return SignupFailure(SignupError.PasskeyRejected(actions.toSignupPasskeyOffer(offersPasskey)))
    }

    /**
     * The SDK turns a registration it can't read away before sending anything, so the session is as it was. Its words
     * aren't kept: they may repeat the registration.
     */
    private fun StepAnswer.Failed.toPasskeyFailure(): SignupFailure =
        if ((error as? EmbeddedAuthException)?.error == EmbeddedAuthError.InvalidInput) {
            SignupFailure(SignupError.PasskeyNotCreated, cause = IllegalArgumentException(REGISTRATION_REFUSED))
        } else {
            toSignupFailure()
        }

    private suspend fun openSignup(): Result<SignupOpened, SignupFailure> {
        // Authorizing replaces the SDK's session, so until the new one is open there is none to rely on.
        sessionEnded = true
        if (connection.isBlank()) return failed(SignupFailure(SignupError.ConnectionMissing))
        val offered = when (val authorized = menuAfter { authorize(connection, capabilities = CAPABILITIES) }) {
            is Result.Error -> return authorized
            is Result.Success -> authorized.data.toSignupOffer()
        }
        if (offered?.isSupported(offersPasskey) != true) {
            Logger.w(
                TAG,
                "No sign-up this flow can finish is offered; required: ${offered?.roles?.required}, " +
                    "passkey required: ${offered?.roles?.requiresPasskey}",
            )
            return Result.Error(SignupFailure(SignupError.Unavailable))
        }
        roles = offered.roles
        return when (val menu = menuAfter { signup() }) {
            is Result.Error -> menu
            is Result.Success -> {
                sessionEnded = false
                Result.Success(SignupOpened(roles, menu.data.toSignupMenu(roles.required, offersPasskey).next))
            }
        }
    }

    private suspend fun identifyAs(identifier: SignupIdentifier): Result<SignupChallenge, SignupFailure> {
        if (sessionEnded) {
            val opened = openSignup()
            if (opened is Result.Error) return opened
        }
        val type = identifier.kind.identifierType
        return when (val menu = menuAfter { identify(identifier.value, type) }) {
            is Result.Error -> menu
            is Result.Success -> menu.data.toSignupMenu().challengeFor(identifier.kind)?.let { Result.Success(it) }
                ?: failed(SignupFailure(SignupError.CodeNotSent))
        }
    }

    private suspend fun sendTo(challenge: SignupChallenge, delivery: PhoneDeliveryMethod?): EmptyResult<SignupFailure> {
        // An email's code has no way to choose; a phone's goes the way given.
        val sent = menuAfter {
            if (delivery == null) challengeEmail(challenge.index) else challengePhone(challenge.index, delivery)
        }
        return when (sent) {
            is Result.Error -> sent
            is Result.Success -> Result.Success(Unit)
        }
    }

    /**
     * Runs one step that always answers with the next menu, and returns the actions in it. A step that finishes
     * without one, or answers with something the user must fix or that ends the sign-up, is the failure it stands for.
     */
    private suspend fun <T> menuAfter(
        step: EmbeddedAuthClient.() -> Request<T, EmbeddedAuthException>,
    ): Result<List<NextAction>, SignupFailure> = when (val answer = steps.run(step)) {
        is StepAnswer.Next -> answer.toSignupFailure()?.let(::failed) ?: Result.Success(answer.actions)
        is StepAnswer.Failed -> failed(answer.toSignupFailure())
        is StepAnswer.Done -> failed(SignupFailure(SignupError.Unknown("A sign-up step ended without a next step")))
    }

    /** Every failure is logged with its cause, and with a [hint] on what to check when there is one, then handed on. */
    private fun failed(failure: SignupFailure, hint: String? = null): Result.Error<SignupFailure> {
        Logger.w(TAG, listOfNotNull("Sign-up step failed: ${failure.error}", hint).joinToString(" "), failure.cause)
        // A failure that ends the sign-up took the SDK's session with it; one the user can fix, or retry, did not.
        if (failure.error is SignupError.Fatal) sessionEnded = true
        return Result.Error(failure)
    }

    private companion object {
        const val TAG = "EmbeddedSignup"

        const val PASSKEY_REJECTED_HINT = "The server refused the passkey. Besides a wrong one, this can mean the app " +
            "isn't set up for passkeys: check the tenant's custom domain, and the package name and SHA-256 " +
            "certificate fingerprint registered on the Auth0 application."

        const val REGISTRATION_REFUSED = "The SDK refused the passkey registration before sending it (InvalidInput)"

        /**
         * What these screens can drive, told to the server so it only offers those: sign-up's own steps, then each
         * kind's, once each. One fixed set, sent once when the sign-up opens, for the whole sign-up.
         */
        val CAPABILITIES: Set<EmbeddedCapability> = buildSet {
            add(EmbeddedCapability.SIGNUP)
            add(EmbeddedCapability.CONFIRM_SIGNUP)
            // What a new account may be asked for once it exists: a phone to set up, then a recovery code to save.
            add(EmbeddedCapability.ENROLL_PHONE)
            add(EmbeddedCapability.ENROLL_RECOVERY_CODE)
            add(EmbeddedCapability.CONFIRM_RECOVERY_CODE)
            SignupKind.entries.forEach { addAll(it.capabilities) }
        }
    }
}
