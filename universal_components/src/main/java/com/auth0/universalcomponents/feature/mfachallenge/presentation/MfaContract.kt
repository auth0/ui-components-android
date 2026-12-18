package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentRefusal
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.PushStatus

/*
 * The MFA flow is a loop: an input goes into [MfaReducer], which returns an [MfaUpdate]; [MfaEngine] shows the new
 * step, runs the commands and hands the effect to whoever hosts MFA. Whatever a command returns comes back in as
 * the next input.
 *
 *   inputs:  MfaIntent (the user did something) · MfaOutcome (the server answered) · a wait is over
 *   outputs: MfaState (what to draw) · MfaCommand (work to run) · MfaEffect (MFA is over)
 *
 * One rule comes from the PRD's additional challenge: in round 2 and later the list shows even with a single factor.
 */

/**
 * The factors one round offers. Round 1 follows the first factor; each time the server asks for one more factor, the
 * next round starts with its own menu. The server decides how many rounds a sign-in needs; there's no limit here.
 */
internal data class MfaRound(val number: Int, val factors: List<MfaFactor>) {

    /** There's a choice, so "Verify another way" is offered. */
    val canSwitch: Boolean
        get() = factors.size > 1

    /** From round 2 on, the server has asked for one more factor. */
    val isAdditional: Boolean
        get() = number > 1

    /** The list is on show: with a choice, and in every additional round, so the user sees why they're asked again. */
    val showsList: Boolean
        get() = canSwitch || isAdditional
}

/** The MFA screen on show, with everything it draws; the steps are mutually exclusive, one per screen. */
internal sealed interface MfaState {

    /** The round's factors, one row each. Shown only when there is more than one. */
    data class ChooseFactor(val round: MfaRound) : MfaState

    /** What the server lets the user set up, one row each. Shown even with one, so the user sees what is being set up. */
    data class ChooseEnrollment(val options: List<EnrollmentOption>) : MfaState

    /**
     * The number to set a phone up with. [number] and [country] are kept when the user comes back from the code step. [error] is
     * what the server refused it for, shown under the field; [requestError] is why a send got no answer. The number is
     * personal data, so [toString] leaves it out.
     */
    data class EnrollNumber(
        val number: String = "",
        val country: String? = null,
        val phase: EnrollPhase = EnrollPhase.Ready,
        val error: NumberError? = null,
        val requestError: MfaError? = null,
    ) : MfaState {
        override fun toString(): String = "EnrollNumber(phase=$phase)"
    }

    /**
     * [factor]'s challenge is going out, and its screen shows once it's out. With a choice the list stays, with that
     * row busy; with one factor, a loading screen shows.
     */
    data class SendingChallenge(val round: MfaRound, val factor: MfaFactor) : MfaState

    /**
     * The push is out and waits for the user's approval; [phase] says what's on its way. It's checked every
     * [everyMs]. [canResend] is the server's say; Resend opens once [resendSecondsLeft] also reaches zero.
     * [failedChecks] counts the checks in a row that failed on the network and were retried quietly.
     */
    data class PushWaiting(
        val round: MfaRound,
        val factor: MfaFactor.Push,
        val phase: PushPhase,
        val everyMs: Long,
        val canResend: Boolean,
        val resendSecondsLeft: Int,
        val failedChecks: Int = 0,
    ) : MfaState

    /**
     * A code waits to be typed: the one that went to the phone or the email address of [factor], the one its
     * authenticator app shows, or one of the user's recovery codes. [phase] says what is on its way; [isWrongCode] is
     * true after the server refused the last code. [resend] is null for a code nothing sends, such as an authenticator
     * app's or a recovery code. [requestError] is why the last check, or the last resend, got no answer, when the screen
     * stays up: a [MfaError.Network], or on a resend a [MfaError.TooManyAttempts]. [isCodeExpired] is true when the server
     * says the code on show timed out but offers another: Verify waits for the new one.
     */
    data class CodeEntry(
        val round: MfaRound,
        val factor: MfaFactor.Code,
        val phase: CodePhase,
        val resend: CodeResend?,
        val isWrongCode: Boolean = false,
        val requestError: MfaError? = null,
        val isCodeExpired: Boolean = false,
    ) : MfaState

    /**
     * A recovery code was right, so it is used up, and [newCode] replaces it: shown for the user to save, and the
     * sign-in goes on once they confirm. [isConfirming] is true while that confirmation is on its way; [requestError] is
     * why the last one got no answer ([MfaError.Network]), when the screen stays up so Continue can be tapped again.
     * [newCode] is the only copy there is, so a user who leaves (Back or Cancel) loses it; "Verify another way" is not
     * offered. A live secret, so it is never written out by [toString].
     *
     * [isSetUp] is true when the code is the one saved after a factor was set up: it is drawn in the sheet that set the
     * factor up, which can't be left, and nothing was typed to get here.
     */
    data class SaveRecoveryCode(
        val round: MfaRound,
        val newCode: String,
        val isConfirming: Boolean = false,
        val requestError: MfaError? = null,
        val isSetUp: Boolean = false,
    ) : MfaState {
        override fun toString(): String = "SaveRecoveryCode(round=$round, isConfirming=$isConfirming)"
    }

    /**
     * The set-up's code was right and the server's recovery code to save did not come: the connection dropped, or the
     * server could not answer ([cause]). The phone is already set up, so the sheet stays on, says so and asks again
     * ("Try again"); [isRetrying] is true while that ask is on its way. Any other failure of the ask (a session that has
     * ended, say) ends the set-up. Like [SaveRecoveryCode] it can't be left.
     */
    data class RecoveryCodeMissing(
        val round: MfaRound,
        val isRetrying: Boolean = false,
        val cause: Cause = Cause.NoConnection,
    ) : MfaState {

        /** Why the code did not come. Both may be tried again: the SDK keeps its session through either. */
        enum class Cause {
            /** No answer reached us: [MfaError.Network]. */
            NoConnection,

            /** The server failed to answer, a 5xx say: [MfaError.Unexpected]. */
            ServerFailed,
        }
    }

    /** MFA ended without signing in, and this screen says why. Leaving it is up to the host. */
    data class Failed(val error: MfaError) : MfaState
}

/**
 * Resend on a code screen. [isOffered] is the server's say; Resend opens once [secondsLeft] also reaches zero. Only a
 * code the server sends has it.
 */
internal data class CodeResend(val isOffered: Boolean, val secondsLeft: Int)

/** What's on its way for the push on show; only one at a time. */
internal sealed interface PushPhase {

    /** Waiting out the interval before the next check. */
    data object Waiting : PushPhase

    /** A check is on its way. */
    data object Checking : PushPhase

    /** The push is being sent again; there are no checks until it's out. */
    data object Resending : PushPhase
}

/** What is on its way for the code screen on show; only one at a time. */
internal enum class CodePhase {

    /** Nothing: the user may type a code. */
    Ready,

    /** The typed code is being checked. */
    Verifying,

    /** The code is being sent again. */
    Resending,
}

/** What is on its way for a set-up screen; only one at a time. */
internal enum class EnrollPhase { Ready, Sending }

/** Why the server refused a number or a send, shown under the number field. */
internal enum class NumberError { Invalid, TooManyRequests }

/** What the user did on an MFA screen. */
internal sealed interface MfaIntent {

    data class SelectFactor(val factor: MfaFactor) : MfaIntent

    /** "Verify another way": back to the list. Only offered when there is a choice. */
    data object ChooseAnotherFactor : MfaIntent

    /** System back or the top-bar arrow. */
    data object Back : MfaIntent

    /** The app's Cancel on any screen: leaves MFA at once, where Back may only step back to the list. */
    data object Cancel : MfaIntent

    /** Sends the code the user typed. A live credential, so [toString] leaves it out. */
    data class SubmitCode(val code: String) : MfaIntent {
        override fun toString(): String = "SubmitCode"
    }

    /** The user has saved the new recovery code: the sign-in goes on. */
    data object ConfirmRecoveryCode : MfaIntent

    /** Sends the push, or the code, to the same device, phone or address again. */
    data object Resend : MfaIntent

    /** Continue on the number screen. The number is personal data, so [toString] leaves it out. */
    data class SubmitNumber(val number: String, val country: String?) : MfaIntent {
        override fun toString(): String = "SubmitNumber"
    }

    /** Edit: back to the number, kept as it was typed. */
    data object Edit : MfaIntent

    /** The sheet over the list, where the phone is set up, was closed by the user: back to the list. */
    data object CloseSheet : MfaIntent

    /** A row of the list of things to set up. */
    data class SelectEnrollment(val option: EnrollmentOption) : MfaIntent

    /** "Try again" on the recovery code sheet, when the connection dropped before the code came: asks for it again. */
    data object RetryRecoveryCode : MfaIntent
}

/**
 * What the server answered to a command, in MFA's terms rather than the SDK's; only [MfaEngine] creates these,
 * from what the [com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository] returns.
 */
internal sealed interface MfaOutcome {

    /** The push is out; [pending] says when to check it and whether it may be sent again. */
    data class PushSent(val pending: PushStatus.Pending) : MfaOutcome

    /** Not approved yet; [pending] says when to check again. */
    data class PushPending(val pending: PushStatus.Pending) : MfaOutcome

    data class SignedIn(val credentials: Credentials) : MfaOutcome

    /** The user denied the push; [cause] is the SDK reply behind it. */
    data class PushRejected(val cause: Throwable?) : MfaOutcome

    /** Approved, and the server asks for one more factor: [factors] are the next round's. */
    data class AnotherFactor(val factors: List<MfaFactor>) : MfaOutcome

    /** The code is out; [canResend] says whether the server still offers to send it again. */
    data class CodeSent(val canResend: Boolean) : MfaOutcome

    /** The server did not accept the typed code. */
    data object CodeRejected : MfaOutcome

    /** Checking the typed code, or confirming the new recovery code, failed for a reason other than a wrong code. */
    data class CodeFailed(val error: MfaError) : MfaOutcome

    /** The recovery code was right and is used up; [newCode] replaces it. A live secret, so [toString] hides it. */
    data class RecoveryCodeRotated(val newCode: String) : MfaOutcome {
        override fun toString(): String = "RecoveryCodeRotated"
    }

    /** The push or the code couldn't be sent. */
    data class SendFailed(val error: MfaError) : MfaOutcome

    /**
     * A check on a push already sent failed. [whileInBackground] is true when the app was in the background when it
     * answered, where Android may cut its network (Data Saver, for example) while the user approves elsewhere.
     */
    data class CheckFailed(val error: MfaError, val whileInBackground: Boolean = false) : MfaOutcome

    /** The set-up code is out to [maskedNumber]. */
    data class EnrollSent(val maskedNumber: String) : MfaOutcome

    /** The server refused a send but left the set-up open. */
    data class EnrollRefused(val refusal: EnrollmentRefusal) : MfaOutcome

    /** The code that set a phone up was right, and the server asks for a recovery code to save next. */
    data object RecoveryCodeRequired : MfaOutcome

    /** The recovery code to save is here. A live secret, so [toString] hides it. */
    data class RecoveryCodeFetched(val newCode: String) : MfaOutcome {
        override fun toString(): String = "RecoveryCodeFetched"
    }

    /** The recovery code could not be fetched: a lost connection may be tried again, anything else ends the set-up. */
    data class RecoveryCodeFetchFailed(val error: MfaError) : MfaOutcome
}

/**
 * Work [MfaReducer] asks [MfaEngine] to run, because the reducer itself never waits or calls the server.
 * An intent is the input from the user; a command is the output for the engine.
 */
internal sealed interface MfaCommand {

    data class SendPush(val factor: MfaFactor.Push) : MfaCommand

    data class SendPhoneCode(val factor: MfaFactor.Phone) : MfaCommand

    data class SendEmailCode(val factor: MfaFactor.Email) : MfaCommand

    /** Checks the [code] the user typed for [factor]. A live credential, so [toString] leaves it out. */
    data class VerifyCode(val factor: MfaFactor.Code, val code: String) : MfaCommand {
        override fun toString(): String = "VerifyCode(factor=$factor)"
    }

    /** Tells the server the new recovery code is saved, which finishes the sign-in. */
    data object ConfirmRecoveryCode : MfaCommand

    /** Texts the code that sets a phone up to [number]. The number is personal data, so [toString] hides it. */
    data class EnrollPhone(val number: String) : MfaCommand {
        override fun toString(): String = "EnrollPhone"
    }

    /** Asks the server for the recovery code to save. */
    data object StartRecoveryCode : MfaCommand

    /** Waits [afterMs], then says the next check is due; the reducer decides whether it still is. */
    data class SchedulePushCheck(val afterMs: Long) : MfaCommand

    /** Checks the push once, now. */
    data object CheckPush : MfaCommand

    /**
     * Cancels the wait before the next check, and a push, a code or a code check still waiting for its turn at the SDK,
     * so one the user has left behind is never sent. A call already on its way still finishes, since the SDK can't stop
     * it, and its answer is heard like any other: the reducer drops what no longer fits the screen, and a right code
     * that signs the user in is never lost.
     */
    data object CancelChallengeWork : MfaCommand

    /** Waits one second, then counts the resend wait of the push or code on show down by one. */
    data object CountDownResend : MfaCommand
}

/**
 * How MFA ended, sent once to whoever hosts it. MFA never navigates: the host decides what each one means
 * (embedded login signs in, or goes back to email entry).
 */
internal sealed interface MfaEffect {

    data class Authenticated(val credentials: Credentials) : MfaEffect

    /** The user left MFA, so the sign-in starts over from the first factor. Not an error, so it isn't reported. */
    data object Restart : MfaEffect

    /** MFA failed without signing in; its [MfaState.Failed] screen stays until the user leaves it. */
    data class Failed(val error: MfaError) : MfaEffect
}

/** What [MfaReducer] returns for one input: the state to show, the [commands] to run in order, and maybe an effect. */
internal data class MfaUpdate(
    val state: MfaState,
    val commands: List<MfaCommand> = emptyList(),
    val effect: MfaEffect? = null,
)
