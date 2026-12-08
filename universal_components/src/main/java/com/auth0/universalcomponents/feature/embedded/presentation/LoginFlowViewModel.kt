package com.auth0.universalcomponents.feature.embedded.presentation

import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.domain.network.onError
import com.auth0.universalcomponents.domain.network.onSuccess
import com.auth0.universalcomponents.feature.embedded.domain.model.EmbeddedLoginError
import com.auth0.universalcomponents.feature.embedded.domain.model.LoginFailure
import com.auth0.universalcomponents.feature.embedded.domain.model.LoginOption
import com.auth0.universalcomponents.feature.embedded.domain.repository.EmbeddedLoginRepository
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaErrorHandling
import com.auth0.universalcomponents.feature.mfachallenge.MfaResult
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaEffect
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaEngine
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaReducer
import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.auth0.universalcomponents.utils.ElapsedRealtimeSource
import com.auth0.universalcomponents.utils.PasskeySignIn
import com.auth0.universalcomponents.utils.logging.Logger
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
 * Drives the first factor, by an email with a code or a password, a phone number with a code, a username with its
 * password, or a passkey: [LoginIntent]s in, [LoginState]s out. Each event counts only on the screen it belongs to.
 * A second factor runs in an [MfaEngine] owned here, so the hand-off and its end are plain calls on this ViewModel.
 * The repositories return each failure as a [LoginFailure], so nothing here is caught.
 * [timeSource] measures the wait before another code may be asked for; it keeps counting while the device sleeps.
 */
internal class LoginFlowViewModel(
    private val repository: EmbeddedLoginRepository,
    private val mfaRepository: MfaRepository,
    timeSource: TimeSource = ElapsedRealtimeSource,
) : ViewModel() {

    private val _loginState = MutableStateFlow<LoginState>(LoginState.Loading)
    val loginState: StateFlow<LoginState> = _loginState.asStateFlow()

    /**
     * What is typed on the password screen. Here so a rotation doesn't lose it, and only in memory: it is never
     * in the saved state, so it goes with the process. Kept, hidden, while the password is being checked; emptied when
     * the server rejects it, and once that screen is left: by the host when it sees the step change, and here, as the
     * sign-in ends, fails or moves to MFA, because an app that swaps the screen out inside `onAuthenticated` never draws
     * that frame and this ViewModel outlives the screen.
     */
    internal val typedPassword = mutableStateOf("")

    private val _events = Channel<LoginEvent>(Channel.BUFFERED)

    /**
     * What happens once, not what the screen draws: signing in, and MFA ending with an error (for `onMfaError`; the
     * user leaving MFA is not one). The error event is not a second record of the ending: [finishMfa] derives it from
     * [mfaResult], in one place.
     */
    val events: Flow<LoginEvent> = _events.receiveAsFlow()

    private val _mfaResult = MutableStateFlow<MfaResult?>(null)

    /**
     * How the last MFA ended; null while one runs, and again once the next starts. It is kept, so a headless app that
     * is redrawn (a rotation) still reads it, which an event could not offer. Only [finishMfa] sets it.
     */
    val mfaResult: StateFlow<MfaResult?> = _mfaResult.asStateFlow()

    /** False before the first Start, and again once the flow signed in or was left; the next Start begins anew. */
    private var isRunning = false

    private var runningStep: Job? = null
    private var resendCountdownJob: Job? = null

    /** The first screen's method, the one the tenant lists first; Back from another method's screen returns to it. */
    private var primaryMethod: LoginOption = LoginOption.EmailOtp

    /** The methods this flow can draw, in the tenant's order. The first is [primaryMethod]; the rest are its buttons. */
    private var methods: List<LoginOption> = emptyList()

    /** The server offered to create an account next to the sign-in methods, so the first screen links to it. */
    private var offersSignUp = false

    /** The server offered a passkey, so the first screen shows its button. */
    private var offersPasskey = false

    /** The device couldn't show the passkey sheet, which no new sign-in changes, so its button stays away. */
    private var passkeyUnavailable = false

    /** The country the phone number was last submitted with, so every way back to its screen shows it again. */
    private var typedCountry: Country? = null

    /** The last email, phone number or username submitted, with its method: a way back after a passkey shows it again. */
    private var typedIdentifier: Pair<LoginOption, String>? = null

    /** The first screen when the passkey was tapped, until the sheet answers: closing it brings back its errors. */
    private var beforePasskey: LoginState.CollectOtpIdentifier? = null

    /** It keeps counting while the user is elsewhere, so the password screen shows the wait of the code screen. */
    private val cooldown = CodeCooldown(timeSource)

    fun send(event: LoginIntent) {
        val current = _loginState.value
        when (event) {
            // A Start mid-flow (after a rotation, say) keeps the user's place.
            LoginIntent.Start -> if (!isRunning) {
                isRunning = true
                launchStep { discover() }
            }

            is LoginIntent.SubmitIdentifier ->
                if (current is LoginState.CollectOtpIdentifier && current.method == event.method) {
                    typedCountry = event.country
                    typedIdentifier = event.method to event.value
                    launchStep { submitIdentifier(event.method, event.value) }
                }

            // A tap on a button that was just replaced, or one while a request is on its way, is not a switch.
            is LoginIntent.SwitchMethod ->
                if (current is LoginState.CollectOtpIdentifier && current.canSwitchTo(event.method)) {
                    _loginState.value = identifierStep(event.method)
                }

            is LoginIntent.SubmitOtp -> if (current is LoginState.CollectOtpCode) {
                launchStep { verify(current.method, current.identifier, event.code) }
            }

            is LoginIntent.SubmitPassword -> if (current is LoginState.CollectPassword) {
                launchStep { verifyPassword(current.method, current.identifier, event.password) }
            }

            LoginIntent.Resend ->
                if (current is LoginState.CollectOtpCode && current.canResend) {
                    launchStep { resend(current) }
                }

            LoginIntent.UsePassword -> if (current.canOpenPassword) launchStep { usePassword(current) }

            // The passkey: tapped, then answered by the sheet; and its message, dropped when sign-up opens.
            LoginIntent.UsePasskey, is LoginIntent.PasskeyAnswered, LoginIntent.OpenSignUp -> passkey(current, event)

            // No wait to count down first: nothing was sent since the number was entered, or Back came here from its
            // code, and the server's own limit ends a user who keeps asking.
            is LoginIntent.ChooseDelivery ->
                if (current is LoginState.CollectCodeDelivery && current.canSend(event.delivery)) {
                    launchStep {
                        _loginState.value = current.copy(error = null, isSubmitting = true)
                        sendCode(
                            current.method,
                            current.identifier,
                            current.canUsePassword,
                            delivery = event.delivery,
                            askedIn = current.copy(error = null),
                        )
                    }
                }

            // "Email me a code" on the password screen; the code screen that follows offers the password again. A phone's
            // goes the first way the server lists, so Back from that code skips a choice the user never saw.
            LoginIntent.SendCode ->
                if (current is LoginState.CollectPassword && current.canAskForCode) {
                    launchStep {
                        _loginState.value = current.copy(error = null, isSendingCode = true)
                        sendCode(current.method, current.identifier, canUsePassword = true)
                    }
                }

            LoginIntent.Retry -> if (current is LoginState.Failed) launchStep { retry(current) }

            // Its own event, not Back: a second tap on the screen still sliding out must not leave the login.
            LoginIntent.LeaveMfa -> leaveMfa(current)

            is LoginIntent.MfaErrorAnswered -> answerMfaError(current, event.handling)
        }
    }

    /** An app that doesn't take over leaves the user on MFA's own "not available" screen. */
    private fun answerMfaError(current: LoginState, handling: MfaErrorHandling) {
        if (current is LoginState.AwaitingApp && handling == MfaErrorHandling.NotHandled) {
            _loginState.value = LoginState.Mfa(current.engine, current.identifier, current.method)
        }
    }

    /**
     * Code or password entry goes back to the screen the identifier was typed on, and a secondary method's screen back
     * to the first one. A code goes back to the choice of how to get it, when the user was asked, and that choice to
     * the number's screen. MFA decides its own Back (true); anywhere else leaves (false). Once MFA has ended, its error
     * screen is all that is left of it, so Back leaves it, as its "Start over" does. So does Back while waiting for the
     * app: the user doesn't wait for an app that never answers.
     */
    fun goBack(): Boolean {
        val current = _loginState.value
        if (current is LoginState.Mfa) {
            if (current.engine.isRunning) current.engine.back() else leaveMfa(current)
            return true
        }
        if (current is LoginState.AwaitingApp) {
            _loginState.value = firstScreen(current.method, current.identifier)
            return true
        }
        // Stay put until the request in flight answers, rather than dropping it halfway.
        if (current.isBusy) return true
        // The code, the choice of how to get it and the password are all about one person: back to the number, except a code
        // the user chose how to get, which goes back to that choice.
        current.who?.let { (method, identifier) ->
            _loginState.value = (current as? LoginState.CollectOtpCode)?.askedIn ?: identifierStep(method, identifier)
            return true
        }
        if (current is LoginState.CollectOtpIdentifier && current.method != primaryMethod) {
            _loginState.value = identifierStep(primaryMethod)
            return true
        }
        isRunning = false
        return false
    }

    private suspend fun discover() {
        _loginState.value = LoginState.Loading
        repository.discover()
            .onSuccess { options ->
                // The tenant's order: the first it lists is the first screen, the rest are its buttons.
                methods = options.filter { it in FIRST_FACTORS }.distinct()
                offersSignUp = LoginOption.Signup in options
                offersPasskey = LoginOption.Passkey in options && !passkeyUnavailable
                val primary = methods.firstOrNull()
                if (primary != null) primaryMethod = primary
                _loginState.value = if (primary != null) identifierStep(primary) else LoginState.NoMethodsAvailable
            }
            .onError { failure -> _loginState.value = failed(failure, retryTo = null) }
    }

    /**
     * Tells the server who is signing in, then follows what it lists first: a code is sent at once, or the password is
     * asked for. The other, when offered, is the alternative on that screen.
     */
    private suspend fun submitIdentifier(method: LoginOption, identifier: String) {
        _loginState.value = identifierStep(method, identifier, isSubmitting = true)
        repository.identify(method, identifier)
            .onSuccess { offer -> follow(offer, method, identifier) }
            .onError { failure -> requestFailed(failure, method, identifier) }
    }

    /**
     * A phone offered both a text and a call is asked how it wants its code first; with one way, the code
     * goes that way at once.
     */
    private suspend fun follow(offer: List<LoginOption>, method: LoginOption, identifier: String) {
        val canUsePassword = LoginOption.Password in offer
        // Only a phone with something to send has ways to choose from.
        val choice = if (method == LoginOption.PhoneOtp && offer.isNotEmpty()) repository.phoneCodeChoice() else null
        when {
            // Nothing to send and nothing to ask for.
            offer.isEmpty() -> requestFailed(LoginFailure(EmbeddedLoginError.CodeNotSent(method)), method, identifier)

            offer.first() == LoginOption.Password -> {
                _loginState.value =
                    passwordStep(method, identifier, canSendCode = method in offer, codeDelivery = choice?.usualWay)
            }

            choice != null && choice.ways.size > 1 -> _loginState.value = LoginState.CollectCodeDelivery(
                identifier = identifier,
                ways = choice.ways,
                sentTo = choice.sentTo,
                method = method,
                canUsePassword = canUsePassword,
            )

            else -> sendCode(method, identifier, canUsePassword)
        }
    }

    /**
     * Sends a code to someone the sign-in already knows, and goes to code entry, which offers the password when
     * [canUsePassword]. A phone's goes by [delivery], the user's choice; null is the first way the server lists.
     * [askedIn] is that choice, for Back to return to. Each code sent restarts the resend countdown. A failure here,
     * including no code going out, is one for good: Try again returns to the identifier entry with what was typed kept.
     */
    private suspend fun sendCode(
        method: LoginOption,
        identifier: String,
        canUsePassword: Boolean,
        delivery: PhoneDeliveryMethod? = null,
        askedIn: LoginState.CollectCodeDelivery? = null,
    ) {
        repository.startOtp(method, identifier, delivery)
            .onSuccess { sent ->
                cooldown.start(method, identifier)
                _loginState.value = LoginState.CollectOtpCode(
                    identifier = identifier,
                    method = method,
                    resendSecondsLeft = cooldown.secondsLeft(method, identifier),
                    canUsePassword = canUsePassword,
                    sentTo = sent.sentTo,
                    delivery = sent.delivery,
                    askedIn = askedIn,
                )
                startResendCountdown()
            }
            .onError { failure -> requestFailed(failure, method, identifier) }
    }

    /** Resend: a new code to the same person, the same way as the last. The password stays on offer when it was. */
    private suspend fun resend(current: LoginState.CollectOtpCode) {
        _loginState.value = current.copy(error = null, isResending = true)
        sendCode(current.method, current.identifier, current.canUsePassword, current.delivery, current.askedIn)
    }

    /**
     * "Continue with a password" on the code screen, or on the choice of how to get it: the server is asked again who
     * this is, on a new session, so the password is asked for on one that still offers it. A code that was sent goes
     * with the old one.
     */
    private suspend fun usePassword(current: LoginState) {
        val (method, identifier) = current.who ?: return
        _loginState.value = current.openingPassword()
        repository.identify(method, identifier)
            .onSuccess { offer ->
                if (LoginOption.Password in offer) {
                    val choice = if (method == LoginOption.PhoneOtp) repository.phoneCodeChoice() else null
                    _loginState.value = passwordStep(
                        method,
                        identifier,
                        canSendCode = method in offer,
                        codeDelivery = choice?.usualWay,
                    )
                } else {
                    requestFailed(LoginFailure(EmbeddedLoginError.PasswordNotAvailable), method, identifier)
                }
            }
            .onError { failure -> requestFailed(failure, method, identifier) }
    }

    /**
     * The failure of a request made from the screen on show: a rate limit stays there, since that screen works again
     * once the wait is over; what the user can fix by typing again is shown under the identifier's field; anything else
     * is the full-screen error, whose Try again returns to the identifier entry with what was typed kept.
     */
    private fun requestFailed(failure: LoginFailure, method: LoginOption, identifier: String) {
        val error = failure.error
        if (!error.isRateLimit) typedPassword.value = ""
        _loginState.value = when {
            error.isRateLimit -> _loginState.value.settled(error)
            error.isFixedOnIdentifier -> identifierStep(method, identifier, error = error)
            else -> failed(failure, retryTo = identifierStep(method, identifier))
        }
    }

    /**
     * A wrong, expired or no longer valid code stays on code entry with the error under the field. Any other failure is
     * the full-screen error, and Try again returns to code entry: if the server ended the sign-in, the next Verify says
     * so and Resend is open. A second factor hands over to the MFA flow, which carries on with the same session.
     */
    private suspend fun verify(method: LoginOption, identifier: String, code: String) {
        updateCodeStep { copy(error = null, isSubmitting = true) }
        repository.verifyOtp(code)
            .onSuccess { credentials -> signedIn(credentials) }
            .onError { failure ->
                when (val problem = failure.error) {
                    is EmbeddedLoginError.MfaRequired -> startMfa(method, identifier, problem.factors)

                    EmbeddedLoginError.InvalidCode -> updateCodeStep { copy(error = problem, isSubmitting = false) }

                    // That code can't be used any more, so a new one can be asked for at once.
                    EmbeddedLoginError.CodeExpired, EmbeddedLoginError.CodeNoLongerValid -> {
                        cooldown.end(method, identifier)
                        updateCodeStep { copy(error = problem, isSubmitting = false, resendSecondsLeft = 0) }
                    }

                    else -> if (problem.isRateLimit) {
                        updateCodeStep { copy(error = problem, isSubmitting = false) }
                    } else {
                        _loginState.value = failed(failure, retryTo = _loginState.value.settled(null))
                    }
                }
            }
    }

    /**
     * A wrong password, or too many tries, stays on password entry with the error under the field. Any other failure
     * is the full-screen error, and Try again returns to password entry. A second factor hands over to the MFA flow.
     */
    private suspend fun verifyPassword(method: LoginOption, identifier: String, password: String) {
        updatePasswordStep { copy(error = null, isSubmitting = true) }
        repository.verifyPassword(method, identifier, password)
            .onSuccess { credentials -> signedIn(credentials) }
            .onError { failure ->
                when (val problem = failure.error) {
                    is EmbeddedLoginError.MfaRequired -> startMfa(method, identifier, problem.factors)

                    // The sign-in opened again no longer has a password: as from the code screen, back to the identifier.
                    EmbeddedLoginError.PasswordNotAvailable -> requestFailed(failure, method, identifier)

                    else -> if (problem is EmbeddedLoginError.InvalidPassword || problem.isRateLimit) {
                        // Rejected: none is left on screen, and it can't be sent again without being typed again.
                        typedPassword.value = ""
                        updatePasswordStep { copy(error = problem, isSubmitting = false) }
                    } else {
                        _loginState.value = failed(failure, retryTo = _loginState.value.settled(null))
                    }
                }
            }
    }

    /**
     * The passkey on the first screen. [LoginIntent.UsePasskey] counts only there, and not while busy: the challenge is
     * fetched, and the screen is asked to show the system sheet ([LoginEvent.ShowPasskeySheet]) with the Activity it
     * has by then, because the sheet needs one and a rotation replaces it. The sheet's end comes back as
     * [LoginIntent.PasskeyAnswered]: closing it changes nothing, not even an error that was on screen, and a passkey is
     * checked by the server with the spinner kept on its button. An answer no passkey sign-in is waiting for is dropped.
     */
    private fun passkey(current: LoginState, event: LoginIntent) {
        if (current !is LoginState.CollectOtpIdentifier) return
        when (event) {
            LoginIntent.UsePasskey -> if (current.canUsePasskey) {
                beforePasskey = current
                val entry = current.copy(error = null, passkeyError = null)
                launchStep {
                    _loginState.value = entry.copy(isUsingPasskey = true)
                    when (val request = repository.passkeyRequest()) {
                        is Result.Success -> _events.trySend(LoginEvent.ShowPasskeySheet(request.data))
                        is Result.Error -> passkeyFailed(entry, request.error)
                    }
                }
            }

            is LoginIntent.PasskeyAnswered -> if (current.isUsingPasskey) {
                val entry = current.copy(isUsingPasskey = false)
                val before = beforePasskey
                beforePasskey = null
                when (val answer = event.answer) {
                    PasskeySignIn.Cancelled ->
                        _loginState.value = entry.copy(error = before?.error, passkeyError = before?.passkeyError)
                    PasskeySignIn.NoPasskey -> passkeyFailed(entry, LoginFailure(EmbeddedLoginError.NoPasskey))
                    is PasskeySignIn.Unavailable ->
                        passkeyFailed(entry, LoginFailure(EmbeddedLoginError.PasskeyUnavailable, cause = answer.cause))
                    is PasskeySignIn.Failed ->
                        passkeyFailed(entry, LoginFailure(EmbeddedLoginError.PasskeyFailed, cause = answer.cause))
                    is PasskeySignIn.Signed -> launchStep {
                        when (val result = repository.verifyPasskey(answer.responseJson)) {
                            is Result.Success -> signedIn(result.data)
                            is Result.Error -> passkeyFailed(entry, result.error)
                        }
                    }
                }
            }

            // Sign-up opens over the login, which comes back as it was: without the passkey's message.
            LoginIntent.OpenSignUp -> _loginState.value = current.copy(passkeyError = null)

            else -> Unit
        }
    }

    /**
     * A passkey sign-in failed. No passkey, a failed one or a lost connection shows under its button, and a rate limit
     * under the field, which the user's typing hides. A second factor hands over to MFA. A passkey the server stopped
     * offering, or a device that can't show the sheet, loses its button, and says so under the field. Anything else
     * (the server refused or ended the sign-in) goes full screen, where Try again starts over.
     */
    private fun passkeyFailed(entry: LoginState.CollectOtpIdentifier, failure: LoginFailure) {
        val error = failure.error
        when {
            // Nothing is typed for a passkey: what was typed before, if anything, comes back if the user leaves MFA.
            error is EmbeddedLoginError.MfaRequired -> {
                val (method, typed) = typedIdentifier ?: (LoginOption.Passkey to "")
                startMfa(method, typed, error.factors)
            }

            error == EmbeddedLoginError.PasskeyNotOffered || error == EmbeddedLoginError.PasskeyUnavailable -> {
                Logger.w(TAG, "No passkey button any more: $error", failure.cause)
                offersPasskey = false
                passkeyUnavailable = passkeyUnavailable || error == EmbeddedLoginError.PasskeyUnavailable
                _loginState.value = entry.copy(otherMethods = entry.otherMethods - LoginOption.Passkey, error = error)
            }

            error.isShownUnderPasskey -> {
                // Only a failed passkey is worth a look: no passkey on the device is the user's answer.
                if (error == EmbeddedLoginError.PasskeyFailed) Logger.w(TAG, "Passkey sign-in failed", failure.cause)
                _loginState.value = entry.copy(passkeyError = error)
            }

            // Whether the server got the passkey is unknown, so it isn't sent again: the next tap gets a new challenge.
            error == EmbeddedLoginError.Network ->
                _loginState.value = entry.copy(passkeyError = EmbeddedLoginError.PasskeyConnectionLost)

            error.isRateLimit -> _loginState.value = entry.copy(error = error)

            else -> _loginState.value = failed(failure, retryTo = null)
        }
    }

    /**
     * MFA runs in its own engine, a new one for each visit so nothing from an old one reaches the screen. It stops
     * itself when it ends. It is shown as [LoginState.Mfa] and draws and takes its own taps, so all login sees is Back
     * and how it ends, decided here. [identifier] is what the user typed for the first factor with [method], kept by
     * login (not in the MFA state) to pre-fill it if the user starts over.
     */
    private fun startMfa(method: LoginOption, identifier: String, factors: List<MfaFactor>) {
        typedPassword.value = ""
        _mfaResult.value = null
        val engine = MfaEngine(
            reducer = MfaReducer(factors),
            repository = mfaRepository,
            hostScope = viewModelScope,
            onEffect = { effect -> endMfa(method, identifier, effect) },
        )
        // Shown before it starts, so an end reached while starting replaces this step rather than being overwritten.
        _loginState.value = LoginState.Mfa(engine, identifier, method)
        engine.start()
    }

    /** Back to the first screen: the code or password is spent, so the first factor starts again. Counts only on MFA. */
    private fun leaveMfa(current: LoginState) {
        val mfa = current as? LoginState.Mfa ?: return
        mfa.engine.stop()
        // An ending already recorded (an error screen being left) stays what it was.
        if (_mfaResult.value == null) finishMfa(MfaResult.Ended(MfaError.Cancelled()))
        _loginState.value = firstScreen(mfa.method, mfa.identifier)
    }

    private fun endMfa(method: LoginOption, identifier: String, effect: MfaEffect) {
        when (effect) {
            is MfaEffect.Authenticated -> {
                finishMfa(MfaResult.SignedIn)
                viewModelScope.launch { signedIn(effect.credentials) }
            }
            // The first screen, with what was typed kept when it is the same method.
            MfaEffect.Restart -> {
                finishMfa(MfaResult.Ended(MfaError.Cancelled()))
                _loginState.value = firstScreen(method, identifier)
            }
            // Its error screen stays on show until the user starts over. The engine already logged the failure, once.
            is MfaEffect.Failed -> finishMfa(MfaResult.Ended(effect.error))
        }
    }

    /**
     * The one place an MFA ending is recorded: [mfaResult] keeps it, and an error is also told to the app, once, as
     * a [LoginEvent.MfaFailed]. The user leaving (Cancelled) is a result but not an error, so it is not told.
     */
    private fun finishMfa(result: MfaResult) {
        _mfaResult.value = result
        if (result !is MfaResult.Ended || result.error is MfaError.Cancelled) return
        val error = result.error
        // When no factor can be used the app may take over, so the error screen is held back behind a spinner until it
        // answers. Every other error already has its screen, which the answer doesn't change: it doesn't wait.
        val mfa = _loginState.value as? LoginState.Mfa
        if (mfa != null && error is MfaError.NoEligibleFactors) {
            _loginState.value = LoginState.AwaitingApp(mfa.engine, mfa.identifier, mfa.method)
        }
        _events.trySend(LoginEvent.MfaFailed(error))
    }

    private suspend fun signedIn(credentials: Credentials) {
        typedPassword.value = ""
        _loginState.value = LoginState.Authenticated
        isRunning = false
        _events.send(LoginEvent.Authenticated(credentials))
    }

    /**
     * Redraws the wait once a second, whichever screen is on show, until it is over. Each redraw reads the clock, so a
     * tick the system held back (the device asleep) is made up for on the next one.
     */
    private fun startResendCountdown() {
        resendCountdownJob?.cancel()
        resendCountdownJob = viewModelScope.launch {
            while (cooldown.isRunning) {
                delay(ONE_SECOND_MILLIS)
                _loginState.value = _loginState.value.withCurrentWait()
            }
        }
    }

    /** The wait as it stands now, on the code or password screen of the person it is for; any other step is unchanged. */
    private fun LoginState.withCurrentWait(): LoginState = when (this) {
        is LoginState.CollectOtpCode -> copy(resendSecondsLeft = cooldown.secondsLeft(method, identifier))
        is LoginState.CollectPassword -> copy(resendSecondsLeft = cooldown.secondsLeft(method, identifier))
        else -> this
    }

    /** The password screen for [identifier], with the wait before a code may be asked for them. */
    private fun passwordStep(
        method: LoginOption,
        identifier: String,
        canSendCode: Boolean,
        codeDelivery: PhoneDeliveryMethod? = null,
    ) = LoginState.CollectPassword(
        identifier = identifier,
        method = method,
        canSendCode = canSendCode,
        resendSecondsLeft = cooldown.secondsLeft(method, identifier),
        codeDelivery = codeDelivery,
    )

    /** Changes code entry in place, so its countdown carries on; does nothing once that step is left. */
    private inline fun updateCodeStep(change: LoginState.CollectOtpCode.() -> LoginState.CollectOtpCode) {
        val current = _loginState.value as? LoginState.CollectOtpCode ?: return
        _loginState.value = current.change()
    }

    /** Changes password entry in place; does nothing once that step is left. */
    private inline fun updatePasswordStep(change: LoginState.CollectPassword.() -> LoginState.CollectPassword) {
        val current = _loginState.value as? LoginState.CollectPassword ?: return
        _loginState.value = current.change()
    }

    /**
     * The identifier screen for [method]; the other methods are offered on the first screen only, as designed, and a
     * method opened from there is its own screen ([LoginState.CollectOtpIdentifier.isFirst] is false).
     */
    private fun identifierStep(
        method: LoginOption,
        value: String = "",
        isSubmitting: Boolean = false,
        error: EmbeddedLoginError? = null,
    ): LoginState.CollectOtpIdentifier {
        val isFirst = method == primaryMethod
        return LoginState.CollectOtpIdentifier(
            method = method,
            value = value,
            otherMethods = if (isFirst) passkeyButton + methods.filter { it != method } else emptyList(),
            isSubmitting = isSubmitting,
            country = typedCountry.takeIf { method == LoginOption.PhoneOtp && value.isNotEmpty() },
            error = error,
            isFirst = isFirst,
            canSignUp = isFirst && offersSignUp,
        )
    }

    /** The passkey button, first on the first screen when offered: it is the safest way in. */
    private val passkeyButton: List<LoginOption>
        get() = if (offersPasskey) listOf(LoginOption.Passkey) else emptyList()

    /** The first screen, pre-filled with what was typed when it asks for the same [method]. */
    private fun firstScreen(method: LoginOption, identifier: String) =
        identifierStep(primaryMethod, value = if (method == primaryMethod) identifier else "")

    /** The full-screen error. Logged once here, with its cause, so a failure in a live app can be traced. */
    private fun failed(failure: LoginFailure, retryTo: LoginState?): LoginState {
        typedPassword.value = ""
        Logger.e(TAG, "Login step failed: ${failure.error}", failure.cause)
        return LoginState.Failed(failure.error, retryTo)
    }

    private suspend fun retry(failed: LoginState.Failed) {
        val target = failed.retryTo
        // A screen kept for Try again shows the wait as it stands now, not as it stood when it was left.
        if (target != null) _loginState.value = target.withCurrentWait() else discover()
    }

    /** Runs one step at a time; a second tap while one is in flight is dropped. */
    private fun launchStep(block: suspend () -> Unit) {
        if (runningStep?.isActive == true) return
        runningStep = viewModelScope.launch { block() }
    }

    private companion object {
        const val TAG = "LoginFlowViewModel"
        const val ONE_SECOND_MILLIS = 1_000L

        /** The ways in these screens can draw; whichever the tenant lists first is the first screen. */
        val FIRST_FACTORS = setOf(LoginOption.EmailOtp, LoginOption.PhoneOtp, LoginOption.Username)

        /** The server wants the user to wait; the screen they are on works again once it is over. */
        val EmbeddedLoginError.isRateLimit: Boolean
            get() = this == EmbeddedLoginError.TooManyWrongCodes ||
                this == EmbeddedLoginError.TooManyAttempts ||
                this == EmbeddedLoginError.TooManyLogins

        /** Passkey errors shown under its button instead of full screen. */
        val EmbeddedLoginError.isShownUnderPasskey: Boolean
            get() = this == EmbeddedLoginError.NoPasskey || this == EmbeddedLoginError.PasskeyFailed

        /** What the user can fix on the identifier screen, so it shows there rather than on the error screen. */
        val EmbeddedLoginError.isFixedOnIdentifier: Boolean
            get() = this is EmbeddedLoginError.CodeNotSent ||
                this == EmbeddedLoginError.PasswordNotAvailable ||
                this is EmbeddedLoginError.InvalidPassword
    }
}
