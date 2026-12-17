package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.CodeStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentSent
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.PushStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.auth0.universalcomponents.utils.ElapsedRealtimeSource
import com.auth0.universalcomponents.utils.logging.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * One run of MFA: holds the state on show, runs the work [MfaReducer] asks for, and reports the end through
 * [onEffect]. It makes no decisions itself and knows nothing about the first factor, so any host can own it:
 * embedded login today, a standalone MFA component or step-up later. Its work runs in a child of [hostScope]
 * that [stop] cancels, so the host ends MFA with one call.
 *
 * [state] is what [MfaHost] draws, and taps come back through [onIntent]. It is ready as soon as the engine exists,
 * but nothing runs until [start]: the host stores the engine first, so an effect sent while starting finds it.
 * After [stop], [state] keeps its last value (the screen may still be animating out) and taps are ignored.
 *
 * Checks carry on while the app is in the background, so an approval given in another app is seen as soon as the
 * server has it and the screen is up to date when the user comes back.
 *
 * The engine is confined to the main thread: [hostScope] must run on it (the ViewModel's does), and so must every
 * call. Its state is plain, not atomic, because a single thread is what keeps the reducer's read-then-write of [state]
 * safe; making one flag atomic would not make the rest so.
 */
internal class MfaEngine(
    private val reducer: MfaReducer,
    private val repository: MfaRepository,
    hostScope: CoroutineScope,
    private val timeSource: TimeSource = ElapsedRealtimeSource,
    private val onEffect: (MfaEffect) -> Unit,
) {

    private val job = SupervisorJob(hostScope.coroutineContext[Job])
    private val scope = CoroutineScope(hostScope.coroutineContext + job)

    private val initialUpdate = reducer.start()
    private val _state = MutableStateFlow(initialUpdate.state)
    val state: StateFlow<MfaState> = _state.asStateFlow()

    /** The wait before the next push check. The check itself runs on its own, so cancelling this never cuts it off. */
    private var pushCheckTimer: Job? = null

    /**
     * The push check on its way, if any. Every call a factor makes waits for it to be answered and heard before it
     * starts (see [request]), because the answer may start a new round that the call was not meant for.
     */
    private var checkJob: Job? = null

    /**
     * The call a factor is making, whichever factor it is: a push or code sent, a typed code checked, or a new recovery
     * code confirmed. Only one is ever out at a time: the screen stays off limits until it is, and a new round or the
     * list drops it. See [request] for when it can be dropped and what happens to its answer.
     */
    private var requestJob: Job? = null

    /** The one-second wait before the resend countdown moves on. */
    private var resendCountdownJob: Job? = null

    /** True while the app is in the background; only the main thread reads or sets it. */
    private var isInBackground = false

    /** True while a set-up sheet is on screen: a sign-in then waits for it to close, as it is a sheet that slides away. */
    private var isSheetShown = false

    /**
     * The sign-in held back until the sheet is closed. Plain memory: it lives as long as this engine, which the view model
     * keeps, and is never written to a saved state or to the log.
     */
    private var pendingAuthenticated: MfaEffect.Authenticated? = null

    private val _isFinishing = MutableStateFlow(false)

    /**
     * True from the moment the sign-in is held until it is handed on: the sheet closes, with its spinner still turning. It
     * never goes back to false: the engine stops when it hands the sign-in on and is not used again, as the host builds a
     * new one for each visit.
     */
    val isFinishing: StateFlow<Boolean> = _isFinishing.asStateFlow()

    /** Set by the first [start]; the step alone can't tell, since the list looks the same before and after. */
    private var isStarted = false

    /** Runs the first step's work, once: the host calls it right after it stores the engine, and a repeat is ignored. */
    fun start() {
        if (isStarted) return
        isStarted = true
        applyUpdate(initialUpdate)
    }

    fun onIntent(intent: MfaIntent) {
        if (_isFinishing.value) return
        applyUpdate(reducer.handleIntent(_state.value, intent))
    }

    /** System back or the top-bar arrow; MFA decides what it means on the screen on show. */
    fun back() = onIntent(MfaIntent.Back)

    /**
     * Told by whoever draws MFA when the app leaves the foreground. Checks carry on, but a network failure while in
     * the background doesn't count against the push.
     */
    fun onAppBackgrounded() {
        isInBackground = true
    }

    /**
     * Told when the app returns to the foreground: the user may have approved in another app meanwhile, so a waiting
     * push is checked at once instead of after the rest of its wait. Does nothing if the app never left.
     */
    fun onAppForegrounded() {
        if (!isInBackground) return
        isInBackground = false
        applyUpdate(reducer.handleAppForegrounded(_state.value))
    }

    /**
     * Told by the screen that draws a set-up sheet when it comes and goes. While one is on screen, a sign-in is held until
     * [onSheetClosed], so the sheet slides away first; with none (a screen of the app's own, or no screen at all) it is
     * handed on at once. A sheet that goes while one is held, a rotation say, hands it on there and then.
     */
    fun onSheetShown(isShown: Boolean) {
        isSheetShown = isShown
        if (!isShown) deliverPending()
    }

    /** Told when the sheet has slid away: the held sign-in is handed on, once. */
    fun onSheetClosed() = deliverPending()

    /** False once MFA has ended, one way or another; the host then owns what is left on screen. */
    val isRunning: Boolean
        get() = job.isActive

    /**
     * Ends this run: nothing it started reaches the host any more. It can't be undone, so the host builds a new engine
     * for the next visit rather than starting this one again. Nothing is left to clean up: the waits and the countdown
     * are cancelled with the job, and a call already on its way can't be recalled but its answer is dropped.
     */
    fun stop() {
        pendingAuthenticated = null
        job.cancel()
    }

    private fun onOutcome(outcome: MfaOutcome) = applyUpdate(reducer.handleOutcome(_state.value, outcome))

    /** An effect means MFA is over, so the engine stops itself once it has told the host; no timer outlives it. */
    private fun applyUpdate(update: MfaUpdate) {
        if (!job.isActive || pendingAuthenticated != null) return
        _state.value = update.state
        update.commands.forEach(::runCommand)
        update.effect?.let { effect ->
            if (effect is MfaEffect.Authenticated && isSheetShown) holdUntilSheetCloses(effect) else finish(effect)
        }
    }

    private fun finish(effect: MfaEffect) {
        stop()
        onEffect(effect)
    }

    /** The sheet closes first. If the screen never says it has, a moment later the sign-in goes on without it. */
    private fun holdUntilSheetCloses(effect: MfaEffect.Authenticated) {
        pendingAuthenticated = effect
        _isFinishing.value = true
        scope.launch {
            delay(SHEET_CLOSE_TIMEOUT_MILLIS)
            deliverPending()
        }
    }

    /** Hands on the held sign-in, once, whichever of the sheet and the timeout comes first. */
    private fun deliverPending() {
        val effect = pendingAuthenticated ?: return
        pendingAuthenticated = null
        if (job.isActive) finish(effect)
    }

    private fun runCommand(command: MfaCommand) {
        when (command) {
            // Every call a factor makes goes through [request]: a new factor adds its call here, and no waiting rules.
            is MfaCommand.SendPush -> request {
                val sent = repository.sendPush(command.factor)
                onOutcome(sent.toOutcome(MfaOutcome::SendFailed) { MfaOutcome.PushSent(it) })
            }

            is MfaCommand.SendPhoneCode -> request {
                val sent = repository.sendPhoneCode(command.factor)
                onOutcome(sent.toOutcome(MfaOutcome::SendFailed) { MfaOutcome.CodeSent(canResend = it) })
            }

            is MfaCommand.SendEmailCode -> request {
                val sent = repository.sendEmailCode(command.factor)
                onOutcome(sent.toOutcome(MfaOutcome::SendFailed) { MfaOutcome.CodeSent(canResend = it) })
            }

            is MfaCommand.VerifyCode -> request {
                val verified = repository.verifyCode(command.factor, command.code)
                onOutcome(verified.toOutcome(MfaOutcome::CodeFailed) { it.asOutcome() })
            }

            MfaCommand.ConfirmRecoveryCode -> request {
                val confirmed = repository.confirmRecoveryCode()
                onOutcome(confirmed.toOutcome(MfaOutcome::CodeFailed) { it.asOutcome() })
            }

            is MfaCommand.EnrollPhone -> request {
                val sent = repository.enrollPhone(command.number)
                onOutcome(
                    sent.toOutcome(MfaOutcome::SendFailed) { answer ->
                        when (answer) {
                            is EnrollmentSent.Sent -> MfaOutcome.EnrollSent(answer.maskedNumber)
                            is EnrollmentSent.Refused -> MfaOutcome.EnrollRefused(answer.refusal)
                        }
                    },
                )
            }

            MfaCommand.StartRecoveryCode -> request {
                val fetched = repository.enrollRecoveryCode()
                onOutcome(fetched.toOutcome(MfaOutcome::RecoveryCodeFetchFailed) { MfaOutcome.RecoveryCodeFetched(it) })
            }

            is MfaCommand.SchedulePushCheck -> {
                pushCheckTimer?.cancel()
                pushCheckTimer = scope.launch {
                    delay(command.afterMs)
                    applyUpdate(reducer.handlePushCheckDue(_state.value))
                }
            }

            // Not tied to the wait, so leaving the push screen never cuts a check off: an approval that lands after
            // the user picked another device isn't lost. The reducer drops answers that no longer fit the screen.
            MfaCommand.CheckPush -> checkJob = scope.launch { onOutcome(checkPushStatus()) }

            MfaCommand.CancelChallengeWork -> {
                pushCheckTimer?.cancel()
                requestJob?.cancel()
            }

            MfaCommand.CountDownResend -> countDownResend()
        }
    }

    /**
     * The one lane every call a factor makes goes through (a push or code sent, a typed code checked, a new recovery
     * code confirmed), whatever the factor: the one rule lives here, so adding a factor never adds a waiting rule. The
     * call starts, dropping any earlier one that is still waiting, once the push check on its way, if any, has been
     * answered and its answer applied.
     * The SDK runs one step at a time, but waiting in its queue is not enough: the queue hands the call its turn before
     * the check's answer reaches us, and the answer may start a new round that the call was not meant for. A new round
     * or the list cancels the call while it waits here, so nothing goes out for a screen the user never sees.
     *
     * A call still waiting for its turn when its screen is left (the list, a new round, or the end of MFA) is cancelled
     * and never goes out, whatever it is. That matters most for a call that spends something the user can't get back,
     * such as a recovery code, which must not be used up for a screen nobody sees.
     *
     * Once the call is out it can't be recalled: the SDK finishes it whatever happens here, so its session is never left
     * half-updated. Cancelling after that only stops the answer from being heard.
     */
    private fun request(call: suspend () -> Unit) {
        requestJob?.cancel()
        val check = checkJob
        requestJob = scope.launch {
            check?.join()
            call()
        }
    }

    private suspend fun checkPushStatus(): MfaOutcome {
        val checked = repository.checkPushStatus()
        // Read when the answer arrives: that is when a failure is judged.
        val whileInBackground = isInBackground
        return checked.toOutcome({ MfaOutcome.CheckFailed(it, whileInBackground) }) { status ->
            when (status) {
                is PushStatus.Approved -> MfaOutcome.SignedIn(status.credentials)
                is PushStatus.Pending -> MfaOutcome.PushPending(status)
                is PushStatus.AnotherFactor -> MfaOutcome.AnotherFactor(status.factors)
                is PushStatus.Rejected -> MfaOutcome.PushRejected(status.cause)
            }
        }
    }

    /**
     * Replaces any tick still waiting, so a new countdown never loses a second to an old one. A tick counts the whole
     * seconds that really passed (at least the one asked for), so an app that was frozen in the background catches up.
     */
    private fun countDownResend() {
        resendCountdownJob?.cancel()
        val startedAt = timeSource.markNow()
        resendCountdownJob = scope.launch {
            delay(ONE_SECOND_MILLIS)
            val passed = (startedAt.elapsedNow().inWholeMilliseconds + HALF_SECOND_MILLIS) / ONE_SECOND_MILLIS
            applyUpdate(reducer.handleSecondPassed(_state.value, seconds = passed.toInt()))
        }
    }

    /** What the server's answer to a typed code, or to the confirmation of a new recovery code, means for the flow. */
    private fun CodeStatus.asOutcome(): MfaOutcome = when (this) {
        is CodeStatus.Verified -> MfaOutcome.SignedIn(credentials)
        CodeStatus.WrongCode -> MfaOutcome.CodeRejected
        is CodeStatus.AnotherFactor -> MfaOutcome.AnotherFactor(factors)
        is CodeStatus.Rotated -> MfaOutcome.RecoveryCodeRotated(newCode)
        CodeStatus.RecoveryCodeNext -> MfaOutcome.RecoveryCodeRequired
    }

    /** A failure is logged once here, with its cause, so it can be traced in a live app. */
    private inline fun <T> Result<T, MfaError>.toOutcome(
        onFailure: (MfaError) -> MfaOutcome,
        onSuccess: (T) -> MfaOutcome,
    ): MfaOutcome = when (this) {
        is Result.Success -> onSuccess(data)
        is Result.Error -> {
            Logger.e(TAG, "MFA step failed: $error", error)
            onFailure(error)
        }
    }

    private companion object {
        const val TAG = "MfaEngine"
        const val ONE_SECOND_MILLIS = 1_000L
        const val HALF_SECOND_MILLIS = 500L
        const val SHEET_CLOSE_TIMEOUT_MILLIS = 1_000L
    }
}
