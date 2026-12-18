package com.auth0.universalcomponents.feature.embedded.signup.domain.model

import com.auth0.universalcomponents.domain.error.ResultError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption

/**
 * Why a sign-up step didn't go through. It only names the problem; the presentation layer picks the words. The groups
 * say what the user can do about it: fix it where they are, start over, or try the same step again.
 */
internal sealed interface SignupError {

    /** The user can fix it on the screen they are on: the sign-up goes on, with a message under the field. */
    sealed interface Fixable : SignupError

    /**
     * The sign-up is over: only "Start over" follows, because the SDK clears its session on every failure except a
     * continuation or a network error, and a server error (5xx) may drop it on the server: another try would find none.
     */
    sealed interface Fatal : SignupError

    /** The request never arrived, or failed in a way that left the session: the same step can be tried again. */
    sealed interface Transient : SignupError

    data object InvalidEmail : Fixable

    data object InvalidPhone : Fixable

    data object InvalidCode : Fixable

    /** The server offered no way to send a code. */
    data object CodeNotSent : Fixable

    /** The connection's password policy refused the password; another one may pass. */
    data object InvalidPassword : Fixable

    /** The server wants a password after all: it was optional when the screen opened. */
    data object PasswordRequired : Fixable

    /** The connection takes no password after all: the account is asked for again without it. Never shown. */
    data object PasswordNotAccepted : Fixable

    /** No passkey came out of the system sheet, or the SDK couldn't send it: the offer is kept, so it can be tried again. */
    data object PasskeyNotCreated : Fixable

    /**
     * Nothing on the device can create a passkey, or none is on offer any more: only going on without one is left,
     * unless the passkey is required, which ends the sign-up.
     */
    data object PasskeyUnavailable : Fixable

    /**
     * The server refused the passkey. [next] is the new offer it made, which a retry answers; null when it made none,
     * which leaves only going on without a passkey, or ends the sign-up when the passkey is required.
     */
    data class PasskeyRejected(val next: SignupPasskeyOffer?) : Fixable

    data object TooManyAttempts : Fatal

    data object TooManyWrongCodes : Fatal

    /** Ends the sign-up, except on a phone's code screen ([SignupKind.recoversExpiredCode]), which asks for a new code. */
    data object CodeExpired : Fatal

    data object TooManyCodesRequested : Fatal

    /** Refused before the account existed, for example by a pre-registration Action. */
    data object Denied : Fatal

    /** The server closed its session over an email address or phone number it found wrong: nothing to fix on a screen. */
    data class IdentifierRejected(val kind: SignupKind) : Fatal

    /** The password is known from a data breach, so the server ended the sign-up. */
    data object PasswordLeaked : Fatal

    /** Anything else that closed the session, or an answer this flow has no screen for. */
    data object Ended : Fatal

    /** The account was created, but the tenant wants more than this flow runs. */
    data object MoreStepsRequired : Fatal

    /**
     * The account was created, or already existed without a second factor, and the tenant asks for one of [options] to be
     * set up before the user is signed in. It is no ending, so it is none of [Fixable], [Fatal] or [Transient], and the
     * SDK's session stays open: the session carries on in MFA, so the view model takes it before the reducer sees it.
     * This is the sign-up's one coupling to MFA's domain (the view model and the host are the others).
     */
    data class SetUpRequired(val options: List<EnrollmentOption>) : SignupError

    /** No connection was given, so opening again can't change that. */
    data object ConnectionMissing : Fatal

    /** The connection offers no sign-up this flow can finish. Only opening a sign-up returns it. */
    data object Unavailable : Fatal

    data object Network : Transient

    /**
     * An exception that isn't the SDK's, or an answer this flow has no screen for. What state the session is in is
     * unknown, so only starting over is safe. [message] says what actually failed, for the logs; it's debug output,
     * never shown.
     */
    data class Unknown(val message: String) : Fatal
}

/**
 * How a sign-up step failed; the repository returns it inside a [com.auth0.universalcomponents.domain.network.Result].
 * [cause] is the original failure, kept for its stack trace; it's null for the checks we make ourselves.
 */
internal data class SignupFailure(
    val error: SignupError,
    val cause: Throwable? = null,
) : ResultError
