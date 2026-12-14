package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.feature.embedded.presentation.CodeCooldown
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupPasskeyOffer
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.auth0.universalcomponents.utils.PasskeyCreation

/*
 * A sign-up is a loop, as MFA is: an input goes into [SignupReducer], which returns a [SignupUpdate]; [SignupViewModel]
 * shows the new state, runs the commands and hands the effect to whoever hosts the sign-up. Whatever a command returns
 * comes back in as the next input.
 *
 *   inputs:  SignupIntent (the user did something) · SignupOutcome (the server answered) · a second has passed
 *   outputs: SignupState (what to draw) · SignupCommand (work to run) · SignupEffect (what the host must do)
 *
 * The server's menu decides each next screen, never a fixed order. A new kind of identifier is a new [SignupKind] and its
 * screens, and may need rules of its own, as a phone's choice of how to get the code and its expired code did: the
 * compiler lists the exhaustive `when`s on [SignupKind], but not the plain comparisons (`recoversExpiredCode`, a
 * delivery of `null` for an email) that must be checked by hand.
 *
 * When a sign-up asks for more than one identifier, they are all typed on one form but sent one at a time, because the
 * server keeps one code on its way at a time. The rest wait in the [SignupDraft] and are sent by the reducer once the
 * one before is verified. Back and Edit keep what was typed and send nothing.
 */

/** The seconds a code has to wait before another may be asked for, as on the login's code screen. */
internal val RESEND_WAIT_SECONDS = CodeCooldown.DEFAULT_WAIT.inWholeSeconds.toInt()

/**
 * What one sign-up has collected so far: what it asks for ([roles]), the server's latest word on what comes next
 * ([next]), what the user typed, in sending order, and the kinds already verified. [needsPassword] is the server's word,
 * after an account was asked for without one, that it needs a password: from then on the password is required.
 * [refusedPasskeys] counts the passkeys the server or the SDK turned away in this sign-up, each of which stays with the
 * user's credential provider. It lives here, not on the passkey screen, so going Back and Continuing doesn't reset it.
 */
internal data class SignupDraft(
    val roles: SignupRoles,
    val next: SignupNext,
    val typed: List<SignupIdentifier> = emptyList(),
    val verified: Set<SignupKind> = emptySet(),
    val needsPassword: Boolean = false,
    val refusedPasskeys: Int = 0,
) {
    /** More than one kind is asked for: one form for all of them, and Edit may return to the code it left. */
    val isSeveral: Boolean get() = roles.all.size > 1

    /** What was typed and isn't verified yet, in sending order. */
    val pending: List<SignupIdentifier> get() = typed.filter { it.kind !in verified }

    /** The passkey the server offers to create the account with; null when it offers none, or the last one was refused. */
    val passkeyOffer: SignupPasskeyOffer? get() = (next as? SignupNext.ReadyToCreate)?.passkey

    /** Who the account is for: the first identifier verified (required ones come first), else the first typed. */
    val account: SignupIdentifier? get() = typed.firstOrNull { it.kind in verified } ?: typed.firstOrNull()

    fun valueOf(kind: SignupKind): String = typed.firstOrNull { it.kind == kind }?.value.orEmpty()
}

/** What the server turned down on the form, and the field it belongs to. */
internal data class SignupFieldError(val kind: SignupKind, val error: SignupError.Fixable)

/** The screen Edit or Back left, to come back to when the value it waits on is unchanged; only what it needs to redraw. */
internal sealed interface SignupLeftScreen {
    val identifier: SignupIdentifier

    data class Delivery(override val identifier: SignupIdentifier, val challenge: SignupChallenge) : SignupLeftScreen

    data class Code(
        override val identifier: SignupIdentifier,
        val challenge: SignupChallenge,
        val delivery: PhoneDeliveryMethod?,
        val isExpired: Boolean,
    ) : SignupLeftScreen

    /** The password screen for the account of [identifier], with its [rules] and whether a password is required. */
    data class Password(
        override val identifier: SignupIdentifier,
        val rules: List<PasswordRule>,
        val isRequired: Boolean,
    ) : SignupLeftScreen

    /** The passkey screen for the account of [identifier]. */
    data class Passkey(override val identifier: SignupIdentifier) : SignupLeftScreen
}

/**
 * The screens that follow every verified code, the password and the passkey. Back from one returns to the form, and
 * Continue returns to it when nothing changed; another value for an identifier already verified starts a new sign-up.
 */
internal val SignupLeftScreen.followsEveryCode: Boolean
    get() = this is SignupLeftScreen.Password || this is SignupLeftScreen.Passkey

/** The sign-up screen on show, with everything it draws; the states are mutually exclusive, one per screen. */
internal sealed interface SignupState {

    /** Nothing has run yet, or the sign-up was left. Drawn like [Loading], so the first frame is already the spinner. */
    data object Idle : SignupState

    /** The sign-up is opening. Back leaves, as nothing exists yet that leaving would lose. */
    data object Loading : SignupState

    /**
     * The account is being created with no screen to hold the spinner: after "Try again", or when the server needs
     * nothing more to create it. [draft] is what the sign-up collected, for a password the server may still ask for.
     * Back waits, because leaving now would make the account and drop its credentials.
     */
    data class Creating(val draft: SignupDraft) : SignupState

    /**
     * Asks for every kind the sign-up needs, each filled with what was last submitted; a verified one can't change.
     * [entryKind] set means only that kind is asked for, on its own entry screen: with one identifier, or when the server
     * asked for it after a code. [isSubmitting] spins Continue, and [error] is the server's word on one field.
     * [leftScreen] is the screen Edit or Back came from, shown again when Continue finds its value unchanged.
     */
    data class Form(
        val draft: SignupDraft,
        val entryKind: SignupKind? = null,
        val isSubmitting: Boolean = false,
        val error: SignupFieldError? = null,
        val leftScreen: SignupLeftScreen? = null,
    ) : SignupState

    /**
     * A phone [identifier] was accepted and its [challenge] lists more than one way to send the code, so the user
     * chooses before anything is sent. [isSubmitting] spins Continue while the code is on its way, and [error] is what
     * the user can fix here, shown under the choices.
     */
    data class Delivery(
        val identifier: SignupIdentifier,
        val challenge: SignupChallenge,
        val draft: SignupDraft,
        val isSubmitting: Boolean = false,
        val error: SignupError.Fixable? = null,
    ) : SignupState

    /**
     * A [challenge] code went out to [identifier], the way [delivery] says (null for an email). [phase] says what is on
     * its way, and [error] is what the user can fix here, shown under the field. [resendSecondsLeft] counts down from
     * each code sent; Resend opens at zero. [isExpired] means the code timed out, which a phone's code screen survives
     * while nothing else is verified: only a new code helps, so Verify stays off and Resend is open at once.
     */
    data class Code(
        val identifier: SignupIdentifier,
        val challenge: SignupChallenge,
        val delivery: PhoneDeliveryMethod?,
        val draft: SignupDraft,
        val phase: CodePhase = CodePhase.Ready,
        val error: SignupError.Fixable? = null,
        val resendSecondsLeft: Int = RESEND_WAIT_SECONDS,
        val isExpired: Boolean = false,
    ) : SignupState

    /**
     * Every identifier is verified and the server takes a password with the account, under [rules] (none when it sent
     * none). [isRequired] says whether one must be given; when not, the account can be created without one. The
     * typed password isn't here: [SignupViewModel] holds it for the field. [request] is the request on its way, if any,
     * with the password it sent. [error] is the server's word on the password, shown under the field.
     */
    data class Password(
        val draft: SignupDraft,
        val rules: List<PasswordRule>,
        val isRequired: Boolean,
        val request: PasswordRequest? = null,
        val error: SignupError.Fixable? = null,
    ) : SignupState {
        val isSubmitting: Boolean get() = request != null
        val sending: PasswordSending? get() = request?.sending

        /** Create account spins, also while the account is sent again without the password. */
        val isCreating: Boolean get() = sending != null && sending != PasswordSending.ContinueWithout

        /** "Continue without password" spins. */
        val isContinuingWithout: Boolean get() = sending == PasswordSending.ContinueWithout

        /** Sent again by "Try again", so drawn full screen, as "Try again" does for an account. */
        val isRetrying: Boolean get() = request?.isRetry == true
    }

    /**
     * Every identifier is verified and the account can be created with a passkey: the one on offer in [draft]
     * ([SignupDraft.passkeyOffer]), or none left, when only going on without one is. [afterPassword] is the password
     * screen "Continue without password" came from, which Back returns to; null when no password was asked for.
     * [sending] says what is on its way. [error] is why the last try failed; it stays until the account exists or the
     * screen is left, and the screen hides it while something is on its way.
     */
    data class Passkey(
        val draft: SignupDraft,
        val afterPassword: SignupLeftScreen.Password? = null,
        val sending: PasskeySending? = null,
        val error: SignupError.Fixable? = null,
    ) : SignupState {
        val offer: SignupPasskeyOffer? get() = draft.passkeyOffer
        val isSubmitting: Boolean get() = sending != null

        /** A passkey can be created: the server's current offer is still there. */
        val canCreate: Boolean get() = offer != null

        /** The account can be created without a passkey: only while the passkey isn't required. */
        val canSkip: Boolean get() = !draft.roles.requiresPasskey

        /** Create a passkey spins, from the tap until the account exists. */
        val isCreating: Boolean get() = sending == PasskeySending.Sheet || sending == PasskeySending.Account

        /** "Continue without a passkey" spins. */
        val isContinuingWithout: Boolean get() = sending == PasskeySending.ContinueWithout

        /** The account request is on its way, with a passkey or without one. */
        val isSendingAccount: Boolean get() = sending == PasskeySending.Account || isContinuingWithout
    }

    /** The account exists and the credentials went to the host. */
    data object Authenticated : SignupState

    /** The connection offers no sign-up this flow can finish. */
    data object Unavailable : SignupState

    /**
     * The sign-up couldn't go on, for [error], which is never one the user can fix on a field. [retry] says what
     * "Try again" does; null means the sign-up is over and only "Start over" follows.
     */
    data class Failed(
        val error: SignupError,
        val retry: SignupRetry? = null,
    ) : SignupState
}

/** What is on its way for the code screen on show; only one at a time. */
internal enum class CodePhase {

    /** Nothing: the user may type a code. */
    Ready,

    /** The typed code is being checked. */
    Verifying,

    /** The code is being sent again. */
    Resending,

    /** The code was accepted, and the next identifier the user typed is being sent. */
    SendingNext,
}

/**
 * The account request on its way from the password screen: which action sent it, the [password] it carries (null for
 * none), and whether "Try again" sent it. The password is kept only until the answer comes, so "Try again" after a lost
 * connection can send it again: the SDK keeps none. A live credential, so [toString] leaves it out.
 */
internal data class PasswordRequest(
    val sending: PasswordSending,
    val password: String? = null,
    val isRetry: Boolean = false,
) {
    override fun toString(): String = "PasswordRequest($sending, withPassword=${password != null}, isRetry=$isRetry)"
}

/** The action on the password screen that asked for the account, so it is the one that spins. */
internal enum class PasswordSending {

    /** Create account, with the typed password. */
    CreateAccount,

    /** "Continue without password". */
    ContinueWithout,

    /** Create account again without the password, which the connection doesn't take; Create account goes on spinning. */
    CreateAccountWithout,
}

/** The action on the passkey screen that is on its way, so it is the one that spins. */
internal enum class PasskeySending {

    /** Create a passkey: the system sheet is up. */
    Sheet,

    /** Create a passkey: the sheet returned one, and the account is being created with it. */
    Account,

    /** "Continue without a passkey": the account is being created with neither password nor passkey. */
    ContinueWithout,
}

/** Where "Try again" leads from [SignupState.Failed]. */
internal sealed interface SignupRetry {

    /** Back to the screen the request was made from, as it was. */
    data class ReturnTo(val state: SignupState) : SignupRetry

    /** The last code was verified and only the account is missing, so it is created again, without asking for the code. */
    data class CreateAccount(val draft: SignupDraft) : SignupRetry

    /** The code on [from] was verified, but sending the next identifier failed, so it is sent again. */
    data class ContinueAfterVerified(val from: SignupState.Code) : SignupRetry

    /** The account asked for from the password [screen] got no answer, so the same request goes again. */
    data class ResendPassword(val screen: SignupState.Password, val request: PasswordRequest) : SignupRetry

    /** Nothing to go back to: the sign-up opens again. */
    data object Reopen : SignupRetry
}

/** What the user did on a sign-up screen. */
internal sealed interface SignupIntent {

    /** The screen appeared. Counts once: a repeat while the sign-up runs changes nothing. */
    data object Start : SignupIntent

    /** Continue on the form, with what was typed; an optional field left empty is left out. */
    data class SubmitForm(val identifiers: List<SignupIdentifier>) : SignupIntent

    /** Sends the code the user typed. A live credential, so [toString] leaves it out. */
    data class SubmitCode(val code: String) : SignupIntent {
        override fun toString(): String = "SubmitCode"
    }

    /** Continue on the screen that asks how to get the code: it goes this way. Counts only if the number takes it. */
    data class ChooseDelivery(val delivery: PhoneDeliveryMethod) : SignupIntent

    /** A new code, to the same address as the last and the way the last went. */
    data object Resend : SignupIntent

    /**
     * Create account on the password screen, with the password as typed. Counts only once it meets every rule. A live
     * credential, so [toString] leaves it out.
     */
    data class SubmitPassword(val password: String) : SignupIntent {
        override fun toString(): String = "SubmitPassword"
    }

    /** "Continue without password": the account is created without one. Counts only while a password is optional. */
    data object ContinueWithoutPassword : SignupIntent

    /** "Create a passkey": the system sheet opens for the server's offer. Counts only while one is on offer. */
    data object CreatePasskey : SignupIntent

    /** "Continue without a passkey": the account is created without one. Counts only while a passkey is optional. */
    data object ContinueWithoutPasskey : SignupIntent

    /** How the system sheet ended. Counts only while the passkey screen waits for it; the passkey is a live credential. */
    data class PasskeyAnswered(val creation: PasskeyCreation) : SignupIntent

    /** The button on the error screen, "Try again" or "Start over". */
    data object Retry : SignupIntent

    /** System back, the top-bar arrow, Edit on the code screen, or "Go back" when sign-up is unavailable. */
    data object Back : SignupIntent

    /**
     * The host leaves sign-up: the next [Start] opens a new one, unless a code was accepted and the next identifier was
     * on its way. Then the error screen comes back, and "Try again" goes on ([resumeAfterLeaving]).
     */
    data object Leave : SignupIntent
}

/**
 * What the server answered to a command, in sign-up's terms rather than the SDK's; only [SignupViewModel] creates
 * these, from what the repository returns.
 */
internal sealed interface SignupOutcome {

    data class Opened(val roles: SignupRoles, val next: SignupNext) : SignupOutcome

    data class OpenFailed(val error: SignupError) : SignupOutcome

    /** The server accepted [identifier] and will send [challenge]. */
    data class Identified(val identifier: SignupIdentifier, val challenge: SignupChallenge) : SignupOutcome

    /** The code for [challenge] is out, to [identifier], the way [delivery] says. After a timeout it is a new challenge. */
    data class CodeSent(
        val identifier: SignupIdentifier,
        val challenge: SignupChallenge,
        val delivery: PhoneDeliveryMethod?,
    ) : SignupOutcome

    data class Verified(val progress: SignupProgress) : SignupOutcome

    /** The account was created. Holds the credentials, so [toString] leaves them out. */
    data class AccountCreated(val credentials: Credentials) : SignupOutcome {
        override fun toString(): String = "AccountCreated"
    }

    /** A request from the form, delivery or code screen failed: an identifier sent, a code sent, or a code checked. */
    data class RequestFailed(val error: SignupError) : SignupOutcome

    data class CreateFailed(val error: SignupError) : SignupOutcome
}

/**
 * Work [SignupReducer] asks [SignupViewModel] to run, because the reducer itself never waits or calls the server. An
 * intent is the input from the user; a command is the output for the view model.
 */
internal sealed interface SignupCommand {

    /** Opens a sign-up, which also starts it over. */
    data object Open : SignupCommand

    /** Sends [identifier]; [startsOver] opens a new sign-up for it first, as one already verified has spent its own. */
    data class Identify(val identifier: SignupIdentifier, val startsOver: Boolean = false) : SignupCommand

    /**
     * Sends the code for [challenge], to [identifier], the way [delivery] says (null for an email). A resend is the
     * same command.
     */
    data class SendCode(
        val identifier: SignupIdentifier,
        val challenge: SignupChallenge,
        val delivery: PhoneDeliveryMethod?,
    ) : SignupCommand

    /** A new sign-up for [identifier], whose last code timed out, and a code for it the way [delivery] says. */
    data class ReplaceExpiredCode(val identifier: SignupIdentifier, val delivery: PhoneDeliveryMethod?) : SignupCommand

    /** Checks the [code] the user typed. A live credential, so [toString] leaves it out. */
    data class Verify(val code: String) : SignupCommand {
        override fun toString(): String = "Verify"
    }

    /** Creates the account, with [password] or none. A live credential, so [toString] leaves it out. */
    data class CreateAccount(val password: String? = null) : SignupCommand {
        override fun toString(): String = "CreateAccount(withPassword=${password != null})"
    }

    /** Creates the account with the passkey the sheet returned. A live credential, so [toString] leaves it out. */
    data class CreateAccountWithPasskey(val registrationJson: String) : SignupCommand {
        override fun toString(): String = "CreateAccountWithPasskey"
    }

    /** Waits one second, then counts the resend wait on show down by that many; the reducer decides whether to go on. */
    data object CountDownResend : SignupCommand

    /** Stops what is on its way: the sign-up was left, so nothing it started may reach the screen. */
    data object CancelWork : SignupCommand
}

/** What the host must do, once; sign-up never navigates. */
internal sealed interface SignupEffect {

    /** The identifier already had an account, so the server signed that user in: the credentials go to the app. */
    data class SignedIn(val credentials: Credentials) : SignupEffect {
        override fun toString(): String = "SignedIn"
    }

    /** The account was just created: the credentials go to the app, and then the app is told it is a new one. */
    data class AccountCreated(val credentials: Credentials) : SignupEffect {
        override fun toString(): String = "AccountCreated"
    }

    /** A code was accepted and the sign-up went on to another identifier: the screen that follows says so. */
    data class Verified(val kind: SignupKind) : SignupEffect

    /** Shows the system sheet that creates a passkey for [requestJson], and answers with [SignupIntent.PasskeyAnswered]. */
    data class ShowPasskeySheet(val requestJson: String) : SignupEffect {
        override fun toString(): String = "ShowPasskeySheet"
    }

    /** The user leaves sign-up: back to the login when it was opened from there, else out of the flow. */
    data object Exit : SignupEffect
}

/** What [SignupReducer] returns for one input: the state to show, the [commands] to run in order, and maybe an effect. */
internal data class SignupUpdate(
    val state: SignupState,
    val commands: List<SignupCommand> = emptyList(),
    val effect: SignupEffect? = null,
)

/** A request is on its way, so Back waits and the screen fades what can't be tapped. */
internal val SignupState.isBusy: Boolean
    get() = when (this) {
        is SignupState.Form -> isSubmitting
        is SignupState.Delivery -> isSubmitting
        is SignupState.Code -> phase != CodePhase.Ready
        is SignupState.Password -> isSubmitting
        is SignupState.Passkey -> isSubmitting
        is SignupState.Creating -> true
        else -> false
    }

/**
 * The typed password may be held: the password screen is on show, or the error screen over it sends it again with Try
 * again. Anywhere else it is dropped.
 */
internal val SignupState.keepsPassword: Boolean
    get() = this is SignupState.Password || (this is SignupState.Failed && retry is SignupRetry.ResendPassword)

/**
 * What "Try again" does when the screen went away while the next identifier was sent after a code was accepted: the
 * code can't be undone, so it goes on from there. Null for anything else, which a new sign-up replaces. That includes
 * the account on its way: its request finishes without the screen and ends the SDK's session, so it can't be sent again.
 */
internal val SignupState.resumeAfterLeaving: SignupRetry?
    get() = when {
        this is SignupState.Code && phase == CodePhase.SendingNext -> SignupRetry.ContinueAfterVerified(this)
        else -> null
    }
