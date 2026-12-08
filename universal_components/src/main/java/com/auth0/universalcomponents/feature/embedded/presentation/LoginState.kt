package com.auth0.universalcomponents.feature.embedded.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.feature.embedded.domain.model.EmbeddedLoginError
import com.auth0.universalcomponents.feature.embedded.domain.model.LoginOption
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaErrorHandling
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaEngine
import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.auth0.universalcomponents.utils.PasskeySignIn

/**
 * Where the login flow is, with everything its screen shows. The ViewModel moves between steps;
 * the renderer draws one screen per step.
 *
 * Every step is a plain value except [Mfa] and [AwaitingApp], which carry a live engine (a coroutine scope and mutable
 * state). Two of them are equal when they hold the same engine, and a copy points at the same running engine, not a
 * new one, so don't treat them as values like the others.
 */
internal sealed interface LoginState {

    data object Loading : LoginState

    /**
     * The screen asking for what a way to sign in needs first, as [method] says: an email, a phone number or a username.
     * [value] pre-fills the field (a phone number in E.164 form) and [country] is the one it was typed with, so Edit
     * and Try again keep what was typed; null when nothing was typed yet. [otherMethods] are the ones "Continue with"
     * switches to, in the tenant's order; empty hides them. [isFirst] is false on a method's own screen, opened from
     * the first one. [isSubmitting] spins Continue while the request is on its way, and [error] is what the server
     * said that the user can fix here, shown under the field.
     * [isUsingPasskey] spins the passkey button, and [passkeyError] shows under it.
     */
    data class CollectOtpIdentifier(
        val method: LoginOption = LoginOption.EmailOtp,
        val value: String = "",
        val otherMethods: List<LoginOption> = emptyList(),
        val isSubmitting: Boolean = false,
        val country: Country? = null,
        val error: EmbeddedLoginError? = null,
        val isFirst: Boolean = true,
        val canSignUp: Boolean = false,
        val isUsingPasskey: Boolean = false,
        val passkeyError: EmbeddedLoginError? = null,
    ) : LoginState

    /**
     * [isSubmitting] spins Verify; [isResending] busies only the resend row while a new code is on its way.
     * [resendSecondsLeft] counts down from each code sent; Resend opens at zero. [canUsePassword] is whether the server
     * also offers a password, which the screen then offers instead; [isOpeningPassword] spins that button while the
     * server is asked for it. [sentTo] is where the server says the code went, as it hides it (`XXXXXXXXX0128`), for a phone;
     * null when it names none, and for an email, whose address the screen shows as typed. [delivery] is how a phone's code
     * went, so the screen says "Calling" for a call and Resend sends it the same way; null for an email. [askedIn] is the
     * choice of how to get it, when the user was asked: Back returns there.
     */
    data class CollectOtpCode(
        val identifier: String,
        val method: LoginOption = LoginOption.EmailOtp,
        val error: EmbeddedLoginError? = null,
        val isSubmitting: Boolean = false,
        val isResending: Boolean = false,
        val resendSecondsLeft: Int = 0,
        val canUsePassword: Boolean = false,
        val isOpeningPassword: Boolean = false,
        val sentTo: String? = null,
        val delivery: PhoneDeliveryMethod? = null,
        val askedIn: CollectCodeDelivery? = null,
    ) : LoginState

    /**
     * A phone offered both a text and a call: the user chooses how to get the code, and Continue sends it that
     * way. Shown instead of sending at once, so nothing goes out before the user asks. [ways] are in the server's order,
     * the first chosen to begin with. [sentTo] is as on the code screen. [canUsePassword] is whether the server also
     * offers a password, which the screen then offers instead, and [isOpeningPassword] spins that button; [isSubmitting]
     * spins Continue, and [error] sits under the choices.
     */
    data class CollectCodeDelivery(
        val identifier: String,
        val ways: List<PhoneDeliveryMethod>,
        val sentTo: String? = null,
        val method: LoginOption = LoginOption.PhoneOtp,
        val canUsePassword: Boolean = false,
        val isSubmitting: Boolean = false,
        val isOpeningPassword: Boolean = false,
        val error: EmbeddedLoginError? = null,
    ) : LoginState

    /**
     * The password of [identifier], typed as [method]. [canSendCode] is whether the server also offers a code, which
     * the screen then offers instead; [isSendingCode] spins that button, and [isSubmitting] spins Continue.
     * [codeDelivery] is how a phone's code goes from here (the first way the server lists), so the button says "Text me a
     * code" or "Call me with a code"; null for an email.
     * [resendSecondsLeft] is the wait before another code may be asked for, counted from the last one sent to this
     * person, even before they came here.
     */
    data class CollectPassword(
        val identifier: String,
        val method: LoginOption = LoginOption.EmailOtp,
        val canSendCode: Boolean = false,
        val error: EmbeddedLoginError? = null,
        val isSubmitting: Boolean = false,
        val isSendingCode: Boolean = false,
        val resendSecondsLeft: Int = 0,
        val codeDelivery: PhoneDeliveryMethod? = null,
    ) : LoginState

    /**
     * The first factor passed and the server wants a second; MFA carries on with the same session. It draws itself
     * from [engine] and takes its own taps, and login hears only how it ends. [identifier] is what the user typed for
     * the first factor with [method], to pre-fill it if they start over.
     */
    data class Mfa(val engine: MfaEngine, val identifier: String, val method: LoginOption) : LoginState

    /**
     * MFA ended with no factor this app can use, and login waits for the app to say whether it takes over (a spinner
     * shows meanwhile, so an app that does never sees an error flash by). If it doesn't, the [engine]'s own
     * "not available" screen comes back. It is not an MFA screen and not a login error, so it is its own step.
     */
    data class AwaitingApp(val engine: MfaEngine, val identifier: String, val method: LoginOption) : LoginState

    data object Authenticated : LoginState

    /** Try again goes to [retryTo]; when null, it opens a new session. */
    data class Failed(val error: EmbeddedLoginError, val retryTo: LoginState? = null) : LoginState

    data object NoMethodsAvailable : LoginState
}

/** A request for this screen is on its way, so Back waits and the screen fades what can't be tapped. */
internal val LoginState.isBusy: Boolean
    get() = when (this) {
        is LoginState.CollectOtpIdentifier -> isSubmitting || isUsingPasskey
        is LoginState.CollectOtpCode -> isSubmitting || isResending || isOpeningPassword
        is LoginState.CollectCodeDelivery -> isSubmitting || isOpeningPassword
        is LoginState.CollectPassword -> isSubmitting || isSendingCode
        else -> false
    }

/** The same screen with nothing on its way, showing [error] if any. */
internal fun LoginState.settled(error: EmbeddedLoginError?): LoginState = when (this) {
    is LoginState.CollectOtpIdentifier -> copy(error = error, isSubmitting = false, isUsingPasskey = false)
    is LoginState.CollectOtpCode ->
        copy(error = error, isSubmitting = false, isResending = false, isOpeningPassword = false)
    is LoginState.CollectCodeDelivery -> copy(error = error, isSubmitting = false, isOpeningPassword = false)
    is LoginState.CollectPassword -> copy(error = error, isSubmitting = false, isSendingCode = false)
    else -> this
}

/**
 * "Continue with …" opens [method]'s own screen: it is one of the others on offer, and nothing is on its way. A passkey has
 * no screen of its own.
 */
internal fun LoginState.CollectOtpIdentifier.canSwitchTo(method: LoginOption): Boolean =
    !isBusy && method != LoginOption.Passkey && method in otherMethods

/** "Continue with passkey" is on offer, and nothing is on its way. */
internal val LoginState.CollectOtpIdentifier.canUsePasskey: Boolean
    get() = !isBusy && LoginOption.Passkey in otherMethods

/** Resend is open: its wait is over (or the code can't be used any more), and nothing is on its way. */
internal val LoginState.CollectOtpCode.canResend: Boolean
    get() = resendSecondsLeft == 0 && !isBusy

/** "Continue with a password" is on offer, on the code screen or the choice of how to get it, and nothing is on its way. */
internal val LoginState.canOpenPassword: Boolean
    get() = when (this) {
        is LoginState.CollectOtpCode -> canUsePassword && !isBusy
        is LoginState.CollectCodeDelivery -> canUsePassword && !isBusy
        else -> false
    }

/**
 * Who the sign-in is for, as the method they were typed with and what was typed, on the steps that are about one person:
 * the code, the choice of how to get it, and the password. Null on any other.
 */
internal val LoginState.who: Pair<LoginOption, String>?
    get() = when (this) {
        is LoginState.CollectOtpCode -> method to identifier
        is LoginState.CollectCodeDelivery -> method to identifier
        is LoginState.CollectPassword -> method to identifier
        else -> null
    }

/** The same step with the password being opened: its button spins and nothing else can be tapped. */
internal fun LoginState.openingPassword(): LoginState = when (this) {
    is LoginState.CollectOtpCode -> copy(error = null, isOpeningPassword = true)
    is LoginState.CollectCodeDelivery -> copy(error = null, isOpeningPassword = true)
    else -> this
}

/** Continue sends the code [delivery]: a way this number takes, and nothing is on its way. */
internal fun LoginState.CollectCodeDelivery.canSend(delivery: PhoneDeliveryMethod): Boolean =
    delivery in ways && !isBusy

/** "Email me a code" is on offer, the wait since the last code is over, and nothing is on its way. */
internal val LoginState.CollectPassword.canAskForCode: Boolean
    get() = canSendCode && resendSecondsLeft == 0 && !isBusy

/** What the screens ask the ViewModel to do. */
internal sealed interface LoginIntent {

    data object Start : LoginIntent

    /**
     * [method] is the screen it was typed on, so a tap that outlives a switch to the other method is dropped.
     * [country] is the one picked for a phone number, so the screen can show it again.
     */
    data class SubmitIdentifier(
        val method: LoginOption,
        val value: String,
        val country: Country? = null,
    ) : LoginIntent

    /** "Continue with …" on the first screen. Counts only there, and not while a request is on its way. */
    data class SwitchMethod(val method: LoginOption) : LoginIntent

    data class SubmitOtp(val code: String) : LoginIntent

    /** The password for the person on the password screen. It is never printed: a log must not hold it. */
    data class SubmitPassword(val password: String) : LoginIntent {
        override fun toString() = "SubmitPassword(password=***)"
    }

    /** "Continue with a password", on the code screen or the choice of how to get it, when the server also offers one. */
    data object UsePassword : LoginIntent

    /** "Continue with passkey" on the first screen. Counts only there, and not while a request is on its way. */
    data object UsePasskey : LoginIntent

    /** "Sign up" on the first screen: the passkey's message is dropped, so it isn't there when the login comes back. */
    data object OpenSignUp : LoginIntent

    /**
     * How the system passkey sheet ended, after [LoginEvent.ShowPasskeySheet]. Counts only while the sign-in waits for it.
     */
    data class PasskeyAnswered(val answer: PasskeySignIn) : LoginIntent

    /**
     * "Email me a code" ("Text me a code", "Call me with a code" for a phone), on the password screen of someone the server
     * also offers a code. A phone's goes the first way the server lists, with no choice to make.
     */
    data object SendCode : LoginIntent

    /** Continue on the choice of how to get the code: send it [delivery]. */
    data class ChooseDelivery(val delivery: PhoneDeliveryMethod) : LoginIntent

    data object Resend : LoginIntent

    data object Retry : LoginIntent

    /** "Start over" on MFA's error screen: back to the first factor's entry. Counts only while MFA is on show. */
    data object LeaveMfa : LoginIntent

    /** The app's answer to an MFA error it was told about. Counts only while login waits for it. */
    data class MfaErrorAnswered(val handling: MfaErrorHandling) : LoginIntent
}

/**
 * One-time messages from the ViewModel to the screen: each is handled once and never kept, so a rotation cannot
 * repeat it. What the screen draws is [LoginState]; what the user sends in is [LoginIntent].
 */
internal sealed interface LoginEvent {

    /** The user is signed in; the credentials go to the app's `onAuthenticated`. */
    data class Authenticated(val credentials: Credentials) : LoginEvent

    /** MFA ended with an error, for the app's `onMfaError`. The user leaving MFA is not one. */
    data class MfaFailed(val error: MfaError) : LoginEvent

    /**
     * The screen is to show the system passkey sheet for [requestJson], with the Activity it has now, and answer with
     * [LoginIntent.PasskeyAnswered]. The ViewModel holds no Activity, so a rotation can't leave it with a dead one.
     */
    data class ShowPasskeySheet(val requestJson: String) : LoginEvent
}
