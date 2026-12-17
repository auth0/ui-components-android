package com.auth0.universalcomponents.feature.embedded.signup.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupFailure
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.repository.EmbeddedSignupRepository
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaEffect
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaEngine
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaReducer
import com.auth0.universalcomponents.utils.ElapsedRealtimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * Holds the sign-up's [state], runs the work [SignupReducer] asks for and tells the host what to do through [effects].
 * It is the store of the loop described in [SignupContract], as the engine is for MFA, with one decision of its own: a new
 * account that the tenant asks to set a factor up is handed to MFA, on the same session, before the reducer sees the
 * outcome (see [mfa]). Every failure comes back from the repository as a value, already logged with its cause, so
 * nothing is caught here.
 *
 * It is confined to the main thread: [viewModelScope] runs there, and so must every call. Its state is plain, not
 * atomic, because a single thread is what keeps the reducer's read-then-write of [state] safe.
 * [timeSource] measures the wait before another code may be asked for; it keeps counting while the device sleeps.
 */
internal class SignupViewModel(
    private val repository: EmbeddedSignupRepository,
    private val reducer: SignupReducer = SignupReducer(),
    private val timeSource: TimeSource = ElapsedRealtimeSource,
) : ViewModel() {

    private val _state = MutableStateFlow(reducer.initialState)
    val state: StateFlow<SignupState> = _state.asStateFlow()

    private val _mfa = MutableStateFlow<MfaEngine?>(null)

    /**
     * The set-up of a second factor that follows a new account, when the tenant asks for one: a live engine, kept here so a
     * rotation does not lose it. While there is one, [com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaHost]
     * draws it in place of the sign-up screens.
     */
    val mfa: StateFlow<MfaEngine?> = _mfa.asStateFlow()

    private val _effects = Channel<SignupEffect>(Channel.BUFFERED)

    /** What happens once, not what the screen draws: the credentials for the app, and leaving. Never repeated by a rotation. */
    val effects: Flow<SignupEffect> = _effects.receiveAsFlow()

    /**
     * What is typed in the password field. Here so a rotation doesn't lose it, and only in memory: it is never in the
     * saved state, so it goes with the process. Emptied as soon as the sign-up is anywhere it isn't needed
     * ([keepsPassword]): created, left, or ended. What is sent is the password Create account carries, not this.
     */
    var typedPassword by mutableStateOf("")
        private set

    /** The call on its way, if any. The reducer lets only one be out at a time, and the repository runs it alone. */
    private var work: Job? = null

    /** The one-second wait before the resend countdown moves on. */
    private var countdown: Job? = null

    /** [SignupEffect.Exit] was sent for the set-up, so a second tap on Back does not send another. */
    private var hasLeftSetUp = false

    fun send(intent: SignupIntent) {
        if (intent == SignupIntent.Leave) stopSetUp()
        apply(reducer.handleIntent(_state.value, intent))
    }

    /** Back during the set-up: the engine decides, until it has ended, and then leaving is all that is left. */
    fun onSetUpBack() {
        val engine = _mfa.value ?: return
        if (engine.isRunning) engine.back() else leaveSetUp()
    }

    /**
     * The set-up ended or was left: the account already exists, so there is no sign-up form to go back to. The engine is
     * stopped but kept, so the step on show stays drawn while the screen leaves, instead of the form that submitted the
     * account. The host is told once.
     */
    fun leaveSetUp() {
        val engine = _mfa.value ?: return
        if (hasLeftSetUp) return
        hasLeftSetUp = true
        engine.stop()
        _effects.trySend(SignupEffect.Exit)
    }

    /** The sign-up is over for good: nothing of the set-up is kept. */
    private fun stopSetUp() {
        _mfa.value?.stop()
        _mfa.value = null
        hasLeftSetUp = false
    }

    fun onPasswordTyped(password: String) {
        typedPassword = password
    }

    private fun onOutcome(outcome: SignupOutcome) = apply(reducer.handleOutcome(_state.value, outcome))

    private fun apply(update: SignupUpdate) {
        _state.value = update.state
        if (!update.state.keepsPassword) typedPassword = ""
        update.commands.forEach(::run)
        update.effect?.let { _effects.trySend(it) }
    }

    private fun run(command: SignupCommand) {
        when (command) {
            SignupCommand.Open -> launchWork {
                val opened = repository.open()
                onOutcome(opened.asOutcome(SignupOutcome::OpenFailed) { SignupOutcome.Opened(it.roles, it.next) })
            }

            is SignupCommand.Identify -> launchWork {
                val identified = repository.identify(command.identifier, command.startsOver)
                onOutcome(
                    identified.asOutcome(SignupOutcome::RequestFailed) {
                        SignupOutcome.Identified(command.identifier, it)
                    },
                )
            }

            is SignupCommand.SendCode -> launchWork {
                val sent = repository.sendCode(command.challenge, command.delivery)
                onOutcome(
                    sent.asOutcome(SignupOutcome::RequestFailed) {
                        SignupOutcome.CodeSent(command.identifier, command.challenge, command.delivery)
                    },
                )
            }

            is SignupCommand.ReplaceExpiredCode -> launchWork {
                val replaced = repository.replaceExpiredCode(command.identifier, command.delivery)
                onOutcome(
                    replaced.asOutcome(SignupOutcome::RequestFailed) {
                        SignupOutcome.CodeSent(command.identifier, it, command.delivery)
                    },
                )
            }

            is SignupCommand.Verify -> launchWork {
                val verified = repository.verify(command.code)
                // An account that already exists but has no second factor is signed in once it has set one up.
                val signedIn = { credentials: Credentials ->
                    SignupOutcome.Verified(SignupProgress.SignedIn(credentials))
                }
                if (!handsOffToSetUp(verified, signedIn)) {
                    onOutcome(verified.asOutcome(SignupOutcome::RequestFailed) { SignupOutcome.Verified(it) })
                }
            }

            is SignupCommand.CreateAccount -> launchWork {
                onAccountOutcome(repository.createAccount(command.password))
            }

            is SignupCommand.CreateAccountWithPasskey -> launchWork {
                onAccountOutcome(repository.createAccountWithPasskey(command.registrationJson))
            }

            SignupCommand.CountDownResend -> countDownResend()

            SignupCommand.CancelWork -> {
                work?.cancel()
                countdown?.cancel()
            }
        }
    }

    private fun onAccountOutcome(created: Result<Credentials, SignupFailure>) {
        val signedIn = { credentials: Credentials -> SignupOutcome.AccountCreated(credentials) }
        if (!handsOffToSetUp(created, signedIn)) {
            onOutcome(created.asOutcome(SignupOutcome::CreateFailed) { SignupOutcome.AccountCreated(it) })
        }
    }

    /**
     * True when [result] says the tenant wants a second factor set up and MFA took the session over; false otherwise, with
     * nothing done. [signedIn] is what the set-up's sign-in means for this sign-up: a new account, or one that existed.
     */
    private fun handsOffToSetUp(result: Result<*, SignupFailure>, signedIn: (Credentials) -> SignupOutcome): Boolean {
        val setUp = (result as? Result.Error)?.error?.error as? SignupError.SetUpRequired ?: return false
        val mfaRepository = repository.mfaRepository() ?: return false
        startSetUp(setUp, mfaRepository, signedIn)
        return true
    }

    /** MFA runs on this sign-up's own session: the account exists, and the server wants a factor before it signs in. */
    private fun startSetUp(
        setUp: SignupError.SetUpRequired,
        mfaRepository: MfaRepository,
        signedIn: (Credentials) -> SignupOutcome,
    ) {
        // The account is made, so the password goes; the reducer's state, which would drop it, is not told.
        typedPassword = ""
        val engine = MfaEngine(
            reducer = MfaReducer(factors = emptyList(), options = setUp.options),
            repository = mfaRepository,
            hostScope = viewModelScope,
            onEffect = { onSetUpEffect(it, signedIn) },
        )
        _mfa.value = engine
        engine.start()
    }

    private fun onSetUpEffect(effect: MfaEffect, signedIn: (Credentials) -> SignupOutcome) {
        when (effect) {
            // The sheet has slid away, so sign-up goes on as it does for any account: its success screen, then the app.
            is MfaEffect.Authenticated -> {
                stopSetUp()
                onOutcome(signedIn(effect.credentials))
            }

            MfaEffect.Restart -> leaveSetUp()
            // Its error screen stays on show until the user leaves it.
            is MfaEffect.Failed -> Unit
        }
    }

    /** A call already on its way is the SDK's to finish; cancelling only stops its answer from being heard. */
    private fun launchWork(call: suspend () -> Unit) {
        work = viewModelScope.launch { call() }
    }

    /**
     * Replaces any tick still waiting, so a new countdown never loses a second to an old one. A tick counts the whole
     * seconds that really passed (at least the one asked for), so a device that slept catches up.
     */
    private fun countDownResend() {
        countdown?.cancel()
        val startedAt = timeSource.markNow()
        countdown = viewModelScope.launch {
            delay(ONE_SECOND_MILLIS)
            val passed = (startedAt.elapsedNow().inWholeMilliseconds + HALF_SECOND_MILLIS) / ONE_SECOND_MILLIS
            apply(reducer.handleSecondsPassed(_state.value, seconds = passed.toInt().coerceAtLeast(1)))
        }
    }

    private inline fun <D> Result<D, SignupFailure>.asOutcome(
        onFailure: (SignupError) -> SignupOutcome,
        onSuccess: (D) -> SignupOutcome,
    ): SignupOutcome = when (this) {
        is Result.Success -> onSuccess(data)
        is Result.Error -> onFailure(error.error)
    }

    private companion object {
        const val ONE_SECOND_MILLIS = 1_000L
        const val HALF_SECOND_MILLIS = 500L
    }
}
