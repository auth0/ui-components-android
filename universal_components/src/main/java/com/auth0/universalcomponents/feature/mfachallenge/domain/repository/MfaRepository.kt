package com.auth0.universalcomponents.feature.mfachallenge.domain.repository

import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.CodeStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentSent
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.PushStatus

/**
 * The second factor, on the same SDK session the first factor opened. It speaks MFA's own terms, so MFA never sees
 * a login type. Every failure comes back as an [MfaError] inside the [Result]; nothing is thrown but cancellation.
 */
internal interface MfaRepository {

    /** Sends the push; the answer says when to check it first and whether the server offers another push. */
    suspend fun sendPush(factor: MfaFactor.Push): Result<PushStatus.Pending, MfaError>

    /** Checks once whether the user has answered the push. */
    suspend fun checkPushStatus(): Result<PushStatus, MfaError>

    /** Sends the code to the phone; the answer is true while the server still offers to send it again. */
    suspend fun sendPhoneCode(factor: MfaFactor.Phone): Result<Boolean, MfaError>

    /** Sends the code to the email address; the answer is true while the server still offers that address. */
    suspend fun sendEmailCode(factor: MfaFactor.Email): Result<Boolean, MfaError>

    /**
     * Sends the code the user typed for [factor]: the one that went out to its phone or email, or the one its app shows,
     * which needs no sending. A right recovery code is used up, so it is answered with [CodeStatus.Rotated], never a
     * sign-in. A right code for a phone being set up may be answered with [CodeStatus.RecoveryCodeNext] instead of a
     * sign-in: [enrollRecoveryCode] then asks for the code to save.
     */
    suspend fun verifyCode(factor: MfaFactor.Code, code: String): Result<CodeStatus, MfaError>

    /**
     * The user has saved the new recovery code that [verifyCode] returned: finishes the sign-in. The answer is
     * [CodeStatus.Verified], or [CodeStatus.AnotherFactor] when the policy asks for one more.
     */
    suspend fun confirmRecoveryCode(): Result<CodeStatus, MfaError>

    /**
     * Texts the code that sets a phone up to [number]. A refusal that leaves the set-up open (a number the server won't
     * take, too many requests) is an answer, not an error.
     */
    suspend fun enrollPhone(number: String): Result<EnrollmentSent, MfaError>

    /**
     * Asks for the recovery code the server wants saved once a first factor is set up; the answer is the code, shown once.
     * A live secret, so it is never logged.
     */
    suspend fun enrollRecoveryCode(): Result<String, MfaError>
}
