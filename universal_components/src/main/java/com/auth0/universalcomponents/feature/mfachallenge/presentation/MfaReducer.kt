package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.PushStatus
import com.auth0.universalcomponents.utils.isAsciiDigit

/**
 * Every MFA rule in one place: the state on show plus an input gives the next state, maybe with work to run and an
 * effect for the host. [factors] are what the server offered for the first round. Pure, so it needs no Android,
 * coroutines or SDK to test.
 *
 * Answers that arrive after the user moved on: an approval, or a request for another factor, still counts while
 * MFA runs, because the server has already moved on; anything else from a screen the user left is dropped, so it
 * can't fail their next step.
 */
internal class MfaReducer(
    private val factors: List<MfaFactor>,
    options: List<EnrollmentOption> = emptyList(),
) {

    private val enrollment = EnrollmentReducer(options)

    /** A set-up comes first when the server offers one; otherwise the first factor's challenge starts. */
    fun start(): MfaUpdate =
        if (enrollment.isSetUp) enrollment.start() else beginRound(MfaRound(number = 1, factors = factors))

    fun handleIntent(state: MfaState, intent: MfaIntent): MfaUpdate {
        enrollment.handleIntent(state, intent)?.let { return it }
        val unchanged = MfaUpdate(state)
        return when (intent) {
            is MfaIntent.SelectFactor ->
                if (state is MfaState.ChooseFactor && intent.factor in state.round.factors) {
                    select(state.round, intent.factor)
                } else {
                    unchanged
                }

            // Not while a resend is going out: the push or code can't be taken back, and a second pick would send another.
            MfaIntent.ChooseAnotherFactor -> when {
                state is MfaState.PushWaiting && state.round.canSwitch && state.phase != PushPhase.Resending ->
                    showList(state.round)
                state is MfaState.CodeEntry && state.round.canSwitch && state.phase == CodePhase.Ready ->
                    showList(state.round)
                else -> unchanged
            }

            MfaIntent.Back -> goBack(state)

            // Out of MFA from wherever it is; once MFA has ended, leaving is the host's.
            MfaIntent.Cancel -> if (state is MfaState.Failed) unchanged else restart(state)

            MfaIntent.Resend -> when {
                state is MfaState.PushWaiting && state.canResendNow -> resend(state)
                state is MfaState.CodeEntry -> resendCode(state)
                else -> unchanged
            }

            // Only a code that is ready for one, and only a whole one (see [sendable]): the standard screen never sends
            // less, and a replaced screen is held to the same rule.
            is MfaIntent.SubmitCode -> when {
                state !is MfaState.CodeEntry || !state.canSubmit -> unchanged
                else -> state.factor.sendable(intent.code)?.let { code ->
                    MfaUpdate(
                        state.copy(phase = CodePhase.Verifying, isWrongCode = false, requestError = null),
                        listOf(MfaCommand.VerifyCode(state.factor, code)),
                    )
                } ?: unchanged
            }

            MfaIntent.ConfirmRecoveryCode -> confirmRecoveryCode(state)

            // The set-up's own inputs: its rules above have answered them.
            is MfaIntent.SubmitNumber, MfaIntent.Edit, MfaIntent.CloseSheet, is MfaIntent.SelectEnrollment,
            MfaIntent.RetryRecoveryCode -> unchanged
        }
    }

    fun handleOutcome(state: MfaState, outcome: MfaOutcome): MfaUpdate {
        enrollment.handleOutcome(state, outcome)?.let { return it }
        return when (outcome) {
            is MfaOutcome.PushSent -> pushSent(state, outcome.pending)
            is MfaOutcome.PushPending -> pushPending(state, outcome.pending)
            is MfaOutcome.CodeSent -> codeSent(state, outcome.canResend)
            MfaOutcome.CodeRejected -> codeRejected(state)
            is MfaOutcome.CodeFailed -> codeFailed(state, outcome.error)
            is MfaOutcome.RecoveryCodeRotated -> recoveryCodeRotated(state, outcome.newCode)
            // Even after the user moved on: they did approve, so they're signed in. The host shows the success screen.
            is MfaOutcome.SignedIn -> MfaUpdate(state, effect = MfaEffect.Authenticated(outcome.credentials))
            is MfaOutcome.AnotherFactor -> nextRound(state, outcome.factors)
            // Even after the user moved on: the server has closed the session, whichever device asked, so MFA ends with
            // the real reason rather than a later "session ended".
            is MfaOutcome.PushRejected -> fail(MfaError.Rejected(outcome.cause))
            is MfaOutcome.SendFailed -> sendFailed(state, outcome.error)
            is MfaOutcome.CheckFailed -> checkFailed(state, outcome)

            // The set-up's own answers: its rules above have taken them.
            is MfaOutcome.EnrollSent, is MfaOutcome.EnrollRefused, MfaOutcome.RecoveryCodeRequired,
            is MfaOutcome.RecoveryCodeFetched, is MfaOutcome.RecoveryCodeFetchFailed -> MfaUpdate(state)
        }
    }

    /**
     * The app is back in the foreground: the user may have approved in another app meanwhile, so a waiting push is
     * checked now instead of after the wait. A check already on its way is left to answer.
     */
    fun handleAppForegrounded(state: MfaState): MfaUpdate =
        if (state is MfaState.PushWaiting && state.phase == PushPhase.Waiting) {
            MfaUpdate(
                state.copy(phase = PushPhase.Checking),
                listOf(MfaCommand.CancelChallengeWork, MfaCommand.CheckPush),
            )
        } else {
            MfaUpdate(state)
        }

    /** The wait before the next check is over. It checks only if the push is still waiting and nothing is on its way. */
    fun handlePushCheckDue(state: MfaState): MfaUpdate =
        if (state is MfaState.PushWaiting && state.phase == PushPhase.Waiting) {
            MfaUpdate(state.copy(phase = PushPhase.Checking), listOf(MfaCommand.CheckPush))
        } else {
            MfaUpdate(state)
        }

    /**
     * [seconds] of the resend wait have passed: one, or more when the app was frozen meanwhile and catches up,
     * instead of making the user wait the countdown out again. It stops at zero, or once the screen is left.
     */
    fun handleSecondPassed(state: MfaState, seconds: Int = 1): MfaUpdate {
        val secondsLeft = when (state) {
            is MfaState.PushWaiting -> state.resendSecondsLeft
            is MfaState.CodeEntry -> state.resend?.secondsLeft ?: 0
            else -> 0
        }
        if (secondsLeft == 0) return MfaUpdate(state)
        val left = (secondsLeft - maxOf(1, seconds)).coerceAtLeast(0)
        val counted = when (state) {
            is MfaState.PushWaiting -> state.copy(resendSecondsLeft = left)
            is MfaState.CodeEntry -> state.copy(resend = state.resend?.copy(secondsLeft = left))
            else -> state
        }
        return MfaUpdate(counted, if (left > 0) listOf(MfaCommand.CountDownResend) else emptyList())
    }

    /**
     * No factor that can be used here ends MFA. In the first round a single factor goes straight to it. From round 2
     * on, the list comes back even with one factor, headed "One more step", so the user sees why they're asked again
     * (the PRD's additional challenge).
     */
    private fun beginRound(round: MfaRound): MfaUpdate = when {
        round.factors.isEmpty() -> fail(MfaError.NoEligibleFactors())
        round.factors.size == 1 && !round.isAdditional -> select(round, round.factors.single())
        else -> MfaUpdate(MfaState.ChooseFactor(round))
    }

    /**
     * The challenge goes out first; its screen shows once it's out. A code that nothing sends, such as an authenticator
     * app's or a recovery code, has no challenge to wait for: its screen shows at once.
     */
    private fun select(round: MfaRound, factor: MfaFactor): MfaUpdate = when (factor) {
        is MfaFactor.Push -> MfaUpdate(MfaState.SendingChallenge(round, factor), listOf(MfaCommand.SendPush(factor)))
        is MfaFactor.Sent -> MfaUpdate(MfaState.SendingChallenge(round, factor), listOf(sendCode(factor)))
        is MfaFactor.Code -> MfaUpdate(MfaState.CodeEntry(round, factor, CodePhase.Ready, resend = null))
    }

    /** Each way a code travels has its own call; the code the user types back is checked the same way for all. */
    private fun sendCode(factor: MfaFactor.Sent): MfaCommand = when (factor) {
        is MfaFactor.Phone -> MfaCommand.SendPhoneCode(factor)
        is MfaFactor.EnrolledPhone -> MfaCommand.EnrollPhone(factor.number)
        is MfaFactor.Email -> MfaCommand.SendEmailCode(factor)
    }

    /** A first push, or a resend, is out: the checks and the resend wait start. */
    private fun pushSent(state: MfaState, pending: PushStatus.Pending): MfaUpdate {
        val everyMs = checkInterval(pending.retryInMs)
        val waiting = when {
            state is MfaState.SendingChallenge && state.factor is MfaFactor.Push -> MfaState.PushWaiting(
                round = state.round,
                factor = state.factor,
                phase = PushPhase.Waiting,
                everyMs = everyMs,
                canResend = pending.canResend,
                resendSecondsLeft = RESEND_COOLDOWN_SECONDS,
            )

            state is MfaState.PushWaiting && state.phase == PushPhase.Resending -> state.copy(
                phase = PushPhase.Waiting,
                everyMs = everyMs,
                canResend = pending.canResend,
                resendSecondsLeft = RESEND_COOLDOWN_SECONDS,
                failedChecks = 0,
            )

            // A push for a screen the user has left.
            else -> return MfaUpdate(state)
        }
        return MfaUpdate(waiting, listOf(MfaCommand.SchedulePushCheck(everyMs), MfaCommand.CountDownResend))
    }

    /** Still waiting: check again at the server's pace, a little slower when it said we asked too soon. */
    private fun pushPending(state: MfaState, pending: PushStatus.Pending): MfaUpdate {
        if (state !is MfaState.PushWaiting || state.phase != PushPhase.Checking) return MfaUpdate(state)
        val everyMs = if (pending.isSlowDown) {
            checkInterval(maxOf(pending.retryInMs ?: 0, state.everyMs + SLOW_DOWN_STEP_MS))
        } else {
            checkInterval(pending.retryInMs ?: state.everyMs)
        }
        val waiting = state.copy(
            phase = PushPhase.Waiting,
            everyMs = everyMs,
            canResend = pending.canResend,
            failedChecks = 0,
        )
        return MfaUpdate(waiting, listOf(MfaCommand.SchedulePushCheck(everyMs)))
    }

    /** A first code, or a resend, is out: the resend wait starts and the user may type. */
    private fun codeSent(state: MfaState, canResend: Boolean): MfaUpdate {
        val ready = when {
            state is MfaState.SendingChallenge && state.factor is MfaFactor.Sent -> MfaState.CodeEntry(
                round = state.round,
                factor = state.factor,
                phase = CodePhase.Ready,
                resend = CodeResend(isOffered = canResend, secondsLeft = RESEND_COOLDOWN_SECONDS),
            )

            // The code on show is replaced, so what was said about the old one no longer holds.
            state is MfaState.CodeEntry && state.phase == CodePhase.Resending -> state.copy(
                phase = CodePhase.Ready,
                resend = CodeResend(isOffered = canResend, secondsLeft = RESEND_COOLDOWN_SECONDS),
                isWrongCode = false,
                requestError = null,
                isCodeExpired = false,
            )

            // A code for a screen the user has left.
            else -> return MfaUpdate(state)
        }
        return MfaUpdate(ready, listOf(MfaCommand.CountDownResend))
    }

    /** A wrong code is not the end: the user may type another, and the screen says so. */
    private fun codeRejected(state: MfaState): MfaUpdate =
        if (state is MfaState.CodeEntry && state.phase == CodePhase.Verifying) {
            MfaUpdate(state.copy(phase = CodePhase.Ready, isWrongCode = true))
        } else {
            MfaUpdate(state)
        }

    /**
     * A check that failed without saying the code was wrong, if it is still the one on show.
     *
     * - No answer (a dropped connection, or a timeout that may have come after the server got it): the session is alive
     *   and the typed code is untouched, so the screen stays, says so, and the same code can be sent again. Retyping a
     *   code costs the user, and an authenticator app's may already have moved on.
     * - An expired code, when the server still offers to send another: the screen stays with Verify held back and
     *   Resend open at once. Without that offer there is nothing to do, so MFA ends.
     *
     * Any other failure ends MFA.
     */
    private fun codeFailed(state: MfaState, error: MfaError): MfaUpdate {
        if (state is MfaState.SaveRecoveryCode) return confirmFailed(state, error)
        if (state !is MfaState.CodeEntry || state.phase != CodePhase.Verifying) return MfaUpdate(state)
        val resend = state.resend
        return when {
            error is MfaError.Network -> MfaUpdate(state.copy(phase = CodePhase.Ready, requestError = error))
            error is MfaError.TokenExpired && resend != null && resend.isOffered -> MfaUpdate(
                state.copy(phase = CodePhase.Ready, resend = resend.copy(secondsLeft = 0), isCodeExpired = true),
            )
            else -> fail(error)
        }
    }

    /**
     * The recovery code just typed was right, so it is used up: its replacement is shown, and the sign-in waits for the
     * user to save it. An answer for a screen that is no longer the one being checked is dropped, and the new code with
     * it: a user who leaves while the check is on its way (Cancel) loses it, since nothing can recall a call already out.
     */
    private fun recoveryCodeRotated(state: MfaState, newCode: String): MfaUpdate =
        if (state is MfaState.CodeEntry && state.isCheckingRecoveryCode) {
            MfaUpdate(MfaState.SaveRecoveryCode(state.round, newCode))
        } else {
            MfaUpdate(state)
        }

    /**
     * Telling the server the new recovery code is saved got no good answer. A dropped connection keeps the code on show,
     * so Continue can be tapped again; any other failure ends MFA. Dropped when nothing is being confirmed.
     *
     * In a set-up the account and its phone already exist, so ending would leave the user with no credentials: a server
     * that could not answer ([MfaError.Unexpected], a 5xx say) keeps the code on show too, as the SDK keeps its session
     * through it. A session that has ended still ends it, found out by the next tap.
     */
    private fun confirmFailed(state: MfaState.SaveRecoveryCode, error: MfaError): MfaUpdate = when {
        !state.isConfirming -> MfaUpdate(state)
        error is MfaError.Network || (state.isSetUp && error is MfaError.Unexpected) ->
            MfaUpdate(state.copy(isConfirming = false, requestError = error))
        else -> fail(error)
    }

    /** The new recovery code is saved: the server is told, once, and the sign-in finishes on its answer. */
    private fun confirmRecoveryCode(state: MfaState): MfaUpdate =
        if (state is MfaState.SaveRecoveryCode && !state.isConfirming) {
            MfaUpdate(state.copy(isConfirming = true, requestError = null), listOf(MfaCommand.ConfirmRecoveryCode))
        } else {
            MfaUpdate(state)
        }

    /**
     * The user approved and the sign-in needs one more factor: the next round starts with the server's new menu,
     * even when the approval came from a device the user switched away from.
     */
    private fun nextRound(state: MfaState, factors: List<MfaFactor>): MfaUpdate {
        val round = state.roundOrNull ?: return MfaUpdate(state)
        val next = beginRound(MfaRound(round.number + 1, factors))
        return next.copy(commands = listOf(MfaCommand.CancelChallengeWork) + next.commands)
    }

    /**
     * A send fails the flow only while it's the one on show: the first push or code, or a resend. The exception is a
     * code's resend that got no answer, or was refused as too many: the code already on the screen is still good, so the
     * screen stays and says why. Resend opens again after the usual wait, or at once when the code on show has expired.
     */
    private fun sendFailed(state: MfaState, error: MfaError): MfaUpdate {
        if (state is MfaState.CodeEntry && state.phase == CodePhase.Resending) {
            if (error !is MfaError.Network && error !is MfaError.TooManyAttempts) return fail(error)
            val wait = if (state.isCodeExpired) 0 else RESEND_COOLDOWN_SECONDS
            val ready = state.copy(
                phase = CodePhase.Ready,
                resend = CodeResend(isOffered = true, secondsLeft = wait),
                requestError = error,
            )
            return MfaUpdate(
                ready,
                if (wait > 0) listOf(MfaCommand.CountDownResend) else emptyList(),
            )
        }
        val isOnShow = state is MfaState.SendingChallenge ||
            (state is MfaState.PushWaiting && state.phase == PushPhase.Resending)
        return if (isOnShow) fail(error) else MfaUpdate(state)
    }

    /**
     * Any error but a network one means the sign-in session is gone, whichever device asked, so MFA ends with that
     * real error, even if the check came from a screen the user has left: otherwise the next push would fail and
     * the user would be told "session ended" instead of why. A network blip keeps the session, so the push the user
     * may already have approved is checked again quietly, at the same pace; after [QUIET_RETRIES] of those in a row
     * MFA ends. A blip from a check the user has left behind is dropped. A blip while the app is in the
     * background doesn't count: the user is approving in another app, where Android may cut this one's network.
     */
    private fun checkFailed(state: MfaState, failed: MfaOutcome.CheckFailed): MfaUpdate {
        val error = failed.error
        if (error !is MfaError.Network) return fail(error)
        if (state !is MfaState.PushWaiting || state.phase != PushPhase.Checking) return MfaUpdate(state)
        if (!failed.whileInBackground && state.failedChecks >= QUIET_RETRIES) return fail(error)
        val failedChecks = if (failed.whileInBackground) state.failedChecks else state.failedChecks + 1
        val waiting = state.copy(phase = PushPhase.Waiting, failedChecks = failedChecks)
        return MfaUpdate(waiting, listOf(MfaCommand.SchedulePushCheck(state.everyMs)))
    }

    private fun showList(round: MfaRound): MfaUpdate =
        MfaUpdate(MfaState.ChooseFactor(round), listOf(MfaCommand.CancelChallengeWork))

    /** A resend replaces the checks until it's out; an answer to a check still on its way is handled as it comes. */
    private fun resend(state: MfaState.PushWaiting): MfaUpdate = MfaUpdate(
        state.copy(phase = PushPhase.Resending, canResend = false),
        listOf(MfaCommand.CancelChallengeWork, MfaCommand.SendPush(state.factor)),
    )

    /**
     * The code goes out again; until it's out the user can neither type nor leave the screen. Only a code the server
     * sends, with Resend on offer and its wait over, can be sent again.
     */
    private fun resendCode(state: MfaState.CodeEntry): MfaUpdate {
        val factor = state.factor
        val resend = state.resend
        if (factor !is MfaFactor.Sent || resend == null || !state.canResendNow) return MfaUpdate(state)
        return MfaUpdate(
            state.copy(phase = CodePhase.Resending, resend = resend.copy(isOffered = false), requestError = null),
            listOf(sendCode(factor)),
        )
    }

    /**
     * The server can't step back, so Back stays on our side: from the push or the code to the list when there's a
     * choice, otherwise out of MFA to start over. A challenge still going out finishes on its own, and its answer is
     * dropped. Not while a resend is going out, for the reason "Verify another way" is not either: the push can't be
     * taken back, and picking the device again from the list would send another; nor while a typed code, or the new
     * recovery code, is being checked or confirmed. Cancel still leaves. Once MFA has ended, Back is the host's.
     */
    private fun goBack(state: MfaState): MfaUpdate = when (state) {
        is MfaState.PushWaiting -> when {
            state.phase == PushPhase.Resending -> MfaUpdate(state)
            state.round.showsList -> showList(state.round)
            else -> restart(state)
        }
        is MfaState.CodeEntry -> when {
            state.phase != CodePhase.Ready -> MfaUpdate(state)
            state.round.showsList -> showList(state.round)
            else -> restart(state)
        }
        is MfaState.ChooseFactor, is MfaState.SendingChallenge -> restart(state)
        is MfaState.ChooseEnrollment, is MfaState.EnrollNumber, is MfaState.RecoveryCodeMissing -> MfaUpdate(state)
        // The new recovery code is not picked up again: leaving starts the sign-in over, and the code is lost. Not while
        // it is being confirmed, like a typed code being checked: that answer would sign the user in.
        is MfaState.SaveRecoveryCode -> if (state.isConfirming) MfaUpdate(state) else restart(state)
        is MfaState.Failed -> MfaUpdate(state)
    }

    private fun restart(state: MfaState) = MfaUpdate(state, effect = MfaEffect.Restart)

    /** MFA is over: its screen says why, and the host is told. */
    private fun fail(error: MfaError) = MfaUpdate(MfaState.Failed(error), effect = MfaEffect.Failed(error))

    /** The server's wait between checks, or [DEFAULT_CHECK_MS] when it gave none, kept within [CHECK_MS_RANGE]. */
    private fun checkInterval(ms: Long?): Long = (ms ?: DEFAULT_CHECK_MS).coerceIn(CHECK_MS_RANGE)

    /** The push is out, the server still offers another, and the resend wait is over. */
    private val MfaState.PushWaiting.canResendNow: Boolean
        get() = phase != PushPhase.Resending && canResend && resendSecondsLeft == 0

    /** The code is out, the server still offers another, and the resend wait is over. */
    private val MfaState.CodeEntry.canResendNow: Boolean
        get() = phase == CodePhase.Ready && resend?.let { it.isOffered && it.secondsLeft == 0 } == true

    /** A code may be sent for checking when nothing is on its way and the one on show has not expired. */
    private val MfaState.CodeEntry.canSubmit: Boolean
        get() = phase == CodePhase.Ready && !isCodeExpired

    /** The recovery code just typed is on its way to be checked. */
    private val MfaState.CodeEntry.isCheckingRecoveryCode: Boolean
        get() = factor == MfaFactor.RecoveryCode && phase == CodePhase.Verifying

    private val MfaState.roundOrNull: MfaRound?
        get() = when (this) {
            is MfaState.ChooseFactor -> round
            is MfaState.SendingChallenge -> round
            is MfaState.PushWaiting -> round
            is MfaState.CodeEntry -> round
            is MfaState.SaveRecoveryCode -> round
            is MfaState.RecoveryCodeMissing -> round
            is MfaState.ChooseEnrollment, is MfaState.EnrollNumber -> null
            is MfaState.Failed -> null
        }

    /**
     * What goes to the server for what the user typed, or null while it isn't a code yet. A code of digits is whole at
     * six; a recovery code has no fixed length, so it is only cleaned of what a paste brings along and sent when
     * something is left.
     */
    private fun MfaFactor.Code.sendable(typed: String): String? = when (this) {
        MfaFactor.RecoveryCode -> typed.cleanedRecoveryCode().takeIf { it.isNotEmpty() }
        is MfaFactor.Phone, is MfaFactor.EnrolledPhone, is MfaFactor.Email, MfaFactor.AuthenticatorApp ->
            typed.takeIf { it.isWholeCode() }
    }

    /** Six digits, 0 to 9 only (the server reads no other script's), the length the code boxes take. */
    private fun String.isWholeCode(): Boolean = length == CODE_LENGTH && all(Char::isAsciiDigit)

    companion object {
        /** The same wait as resending an emailed code. */
        const val RESEND_COOLDOWN_SECONDS = 60

        /** How many digits a code has. */
        private const val CODE_LENGTH = 6

        /** Checks in a row that may fail on the network before MFA ends. */
        const val QUIET_RETRIES = 3

        /** The wait between checks when the server gives none, and the bounds on the one it gives. */
        const val DEFAULT_CHECK_MS = 2_000L
        val CHECK_MS_RANGE = 1_000L..60_000L

        /** How much longer each wait gets when the server says we asked too soon. */
        const val SLOW_DOWN_STEP_MS = 2_000L
    }
}

private val FORMAT_CHARACTERS = Regex("\\p{Cf}")

/**
 * A recovery code as the user means it. Pasting brings invisible characters along (zero-width spaces, direction marks,
 * a byte-order mark): they look like nothing and make the server call the code wrong, so they go, and so does the space
 * around the code. Case, hyphens and spaces inside the code are the user's and are kept.
 */
internal fun String.cleanedRecoveryCode(): String = replace(FORMAT_CHARACTERS, "").trim()
