package com.auth0.universalcomponents.feature.embedded.signup.data.mapper

import com.auth0.android.embedded.EmbeddedAuthError
import com.auth0.android.embedded.EmbeddedAuthError.InsufficientAuthorization.Reason
import com.auth0.android.embedded.EmbeddedAuthException
import com.auth0.universalcomponents.data.embeddedauth.INVALID_CODE_REASONS
import com.auth0.universalcomponents.data.embeddedauth.StepAnswer
import com.auth0.universalcomponents.feature.embedded.data.mapper.SERVER_ERROR_STATUS
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupFailure
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind

// The server's own word for a wrong email, which the SDK has no reason of its own for. `error_description` is the only
// thing that tells it apart, and it is read here and nowhere else. The server's text is never shown in sign-up.
private const val INVALID_EMAIL = "invalid_email"

/**
 * The kind the server calls wrong in a sentence of its own ("Invalid phone format."), or null. Only these phrases count:
 * a sentence about a code that mentions an email ("Invalid code. Check your email.") is not about the email.
 */
private fun String?.rejectedKind(): SignupKind? {
    val words = this?.lowercase().orEmpty()
    return when {
        "invalid phone" in words -> SignupKind.Phone
        "invalid email" in words -> SignupKind.Email
        else -> null
    }
}

/**
 * What a "not finished yet" answer says about what the user typed, or null when it is just the next menu. A wrong
 * phone number has a reason of its own. A wrong email arrives as a plain continuation with no reason, so only its
 * description tells it apart; either may also come with no reason and a sentence that names it.
 */
internal fun StepAnswer.Next.toSignupFailure(): SignupFailure? = when {
    reason == Reason.NONE && (description == INVALID_EMAIL || description.rejectedKind() == SignupKind.Email) ->
        SignupFailure(SignupError.InvalidEmail)
    reason == Reason.INVALID_PHONE || (reason == Reason.NONE && description.rejectedKind() == SignupKind.Phone) ->
        SignupFailure(SignupError.InvalidPhone)
    reason in INVALID_CODE_REASONS -> SignupFailure(SignupError.InvalidCode)
    reason == Reason.INVALID_PASSWORD -> SignupFailure(SignupError.InvalidPassword)
    reason == Reason.PASSWORD_REQUIRED -> SignupFailure(SignupError.PasswordRequired)
    reason == Reason.PASSWORD_NOT_ACCEPTED -> SignupFailure(SignupError.PasswordNotAccepted)
    else -> null
}

/**
 * Names a failed step in our terms, keeping it as the cause. The SDK ends its session on every failure except a
 * network error, so anything else not named here ends the sign-up. A server error (5xx) ends it too: the server may
 * have dropped the sign-up as it failed, so the same step would find none. The exception is the last step that makes
 * the account: the SDK has already cleared its session before it asks for the tokens, so a network error there is
 * retryable on paper, but the retry finds no session and ends the sign-up.
 */
internal fun StepAnswer.Failed.toSignupFailure(): SignupFailure {
    val exception = error as? EmbeddedAuthException
        ?: return SignupFailure(SignupError.Unknown(error.message ?: error.javaClass.name), cause = error)
    // The server failed, and may have dropped the sign-up with it, whatever the error is named.
    if (exception.statusCode in SERVER_ERROR_STATUS) return SignupFailure(SignupError.Ended, cause = exception)
    // A wrong email or phone number that closed the server's session, named in the server's own words.
    if (exception.error == EmbeddedAuthError.InvalidRequest) {
        exception.description.rejectedKind()?.let {
            return SignupFailure(SignupError.IdentifierRejected(it), cause = exception)
        }
    }
    val named = when (exception.error) {
        EmbeddedAuthError.TooManyAttempts, EmbeddedAuthError.TooManyLogins -> SignupError.TooManyAttempts
        EmbeddedAuthError.TooManyWrongOtpAttempts -> SignupError.TooManyWrongCodes
        EmbeddedAuthError.ChallengeExpired -> SignupError.CodeExpired
        EmbeddedAuthError.PasswordLeaked -> SignupError.PasswordLeaked
        EmbeddedAuthError.TooManyResendAttempts -> SignupError.TooManyCodesRequested
        EmbeddedAuthError.AccessDenied -> SignupError.Denied
        EmbeddedAuthError.Network -> SignupError.Network
        else -> SignupError.Ended
    }
    return SignupFailure(named, cause = exception)
}
