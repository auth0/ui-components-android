package com.auth0.universalcomponents.feature.embedded.signup.presentation

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.components.EntryRole
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginScreenFrame
import com.auth0.universalcomponents.feature.embedded.presentation.resendTitleRes
import com.auth0.universalcomponents.feature.embedded.presentation.screens.CodeDeliveryScreen
import com.auth0.universalcomponents.feature.embedded.presentation.screens.LoginCodeScreen
import com.auth0.universalcomponents.feature.embedded.presentation.screens.LoginEmailScreen
import com.auth0.universalcomponents.feature.embedded.presentation.screens.LoginPhoneScreen
import com.auth0.universalcomponents.feature.embedded.presentation.screens.LoginSuccessScreen
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.mfachallenge.MfaConfiguration
import com.auth0.universalcomponents.feature.mfachallenge.MfaPresentation
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaForegroundEffect
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaHost
import com.auth0.universalcomponents.feature.mfachallenge.presentation.allowsBack
import com.auth0.universalcomponents.feature.mfachallenge.presentation.forDisplay
import com.auth0.universalcomponents.feature.mfachallenge.presentation.isShowingNewRecoveryCode
import com.auth0.universalcomponents.feature.mfachallenge.presentation.screens.NO_CONTEXTUAL_ALTERNATES
import com.auth0.universalcomponents.presentation.ui.components.toast.Auth0ToastHost
import com.auth0.universalcomponents.presentation.ui.components.toast.Auth0ToastMessage
import com.auth0.universalcomponents.presentation.ui.flow.FlowErrorScreen
import com.auth0.universalcomponents.presentation.ui.flow.FlowLoadingScreen
import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.auth0.universalcomponents.presentation.ui.utils.ObserveAsEvents
import com.auth0.universalcomponents.presentation.ui.utils.SecureWindow
import com.auth0.universalcomponents.presentation.ui.utils.crossFadeTransition
import com.auth0.universalcomponents.presentation.ui.utils.stepTransition
import com.auth0.universalcomponents.utils.PasskeyCreation
import com.auth0.universalcomponents.utils.answerSheet
import com.auth0.universalcomponents.utils.createPasskey
import com.auth0.universalcomponents.utils.findActivity
import com.auth0.universalcomponents.utils.logging.Logger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Draws the sign-up's state with the login's own screens and sign-up's words, animates screen changes, and owns the
 * navigation bar, the one Back handler and the effects. It only draws: what each tap means is [SignupReducer]'s.
 *
 * [onAuthenticated] gets the credentials, once. [onAccountCreated] follows it, once, only for an account the user just
 * created (not when the server signed an existing user in) and only when [onAuthenticated] returned. "Email verified"
 * and the like show as a toast over the screen that follows the code (the next identifier's, the password's or the
 * passkey's), which the toast outlasts.
 *
 * When the tenant asks the new account to set a second factor up before it signs in, the sign-up screens give way to the
 * set-up of that factor, drawn as MFA is, with [mfa]'s words and screens. Back and its error screen's "Start over" then
 * leave through [onExit], since the account exists and there is no form to go back to.
 *
 * [onExit] is the user leaving sign-up: Back from any screen but the code screen, the choice of how to get it, the
 * password screen and the passkey screen (which return to the entry, or to the form when it asks for several
 * identifiers; the passkey screen to the password screen it came from), or "Go back"; Back waits while a request is
 * running. [onLogIn], when sign-up was opened from the login, adds "Already have an account? Log in" to the entry of
 * a single identifier; the form of several has no link, and the link is what returns there. The sign-up is left, so the
 * next visit opens a new one, when this leaves the composition, unless it only leaves to be drawn again (a rotation).
 */
@Composable
internal fun SignupHost(
    viewModel: SignupViewModel,
    onAuthenticated: (Credentials) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    onLogIn: (() -> Unit)? = null,
    onAccountCreated: () -> Unit = {},
    mfa: MfaConfiguration = MfaConfiguration(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val setUp by viewModel.mfa.collectAsStateWithLifecycle()
    val currentOnAuthenticated by rememberUpdatedState(onAuthenticated)
    val currentOnAccountCreated by rememberUpdatedState(onAccountCreated)
    val currentOnExit by rememberUpdatedState(onExit)
    // The passkey sheet needs the Activity itself, as it is when the sheet is asked for: a rotation replaces it.
    val currentActivity by rememberUpdatedState(LocalContext.current.findActivity())
    val sheetScope = rememberCoroutineScope()
    // The host's, not the screen's: it stays through the change of screen it was asked for on. Only the kind is kept, so
    // a rotation while the toast shows brings it back, from the start. Each notice is a new toast, even for the same kind.
    var verifiedKind by rememberSaveable { mutableStateOf<SignupKind?>(null) }
    var verifiedCount by rememberSaveable { mutableIntStateOf(0) }
    val verifiedTexts = SignupKind.entries.associateWith { stringResource(it.verifiedToast) }
    val toast = remember(verifiedKind, verifiedCount) {
        verifiedKind?.let { Auth0ToastMessage(verifiedTexts.getValue(it)) }
    }

    LaunchedEffect(viewModel) { viewModel.send(SignupIntent.Start) }
    // Keyed on the ViewModel: a new sign-up (another connection) has effects of its own.
    ObserveAsEvents(viewModel.effects, key1 = viewModel) { effect ->
        effect.handle(
            onAuthenticated = currentOnAuthenticated,
            onAccountCreated = currentOnAccountCreated,
            onVerified = { kind ->
                verifiedKind = kind
                verifiedCount++
            },
            // Not awaited: the sheet must not hold the collector, which stops while the screen is stopped. Started at
            // once, so a screen that goes away before the coroutine would have run still answers that the sheet closed.
            onShowPasskeySheet = { requestJson ->
                sheetScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    viewModel.showPasskeySheet(currentActivity, requestJson)
                }
            },
            onExit = currentOnExit,
        )
    }
    LeaveWhenDisposed(viewModel)

    val send: (SignupIntent) -> Unit = remember(viewModel) { viewModel::send }
    // Once the account exists, MFA owns Back: the sign-up form it would return to is gone.
    val onBack: () -> Unit = remember(viewModel) {
        {
            if (viewModel.mfa.value != null) viewModel.onSetUpBack() else viewModel.send(SignupIntent.Back)
        }
    }
    BackHandler(onBack = onBack)
    MfaForegroundEffect(setUp)
    if (setUp.isShowingNewRecoveryCode()) SecureWindow()
    val setUpConfiguration = remember(mfa) { mfa.forSignup() }

    // The state keeps only the number, and several countries share a dial code (+1), so on Edit or Try again the phone
    // screen would pick one of them itself. The host remembers the country the number was typed with, as the login does.
    var typedCountry by rememberSaveable { mutableIntStateOf(NO_COUNTRY) }

    // The arrow shows what Back would do: once the account exists the engine decides, and it does nothing while a request
    // is on its way or on the recovery code, which can't be gone back from. Otherwise it waits for a request, as the form does.
    val setUpAllowsBack = setUp.allowsBack()

    Box(modifier = modifier.fillMaxSize()) {
        LoginScreenFrame(
            onBack = onBack,
            title = stringResource(R.string.embedded_signup_title),
            isBackEnabled = if (setUp != null) setUpAllowsBack else !state.isBusy,
        ) {
            // The set-up fades in over the sign-up's screens and, once the user is signed in, out again to its success
            // screen; the steps inside each keep their own transitions.
            AnimatedContent(
                targetState = setUp,
                contentKey = { it != null },
                transitionSpec = { crossFadeTransition() },
                modifier = Modifier.fillMaxSize(),
                label = "signupSetUp",
            ) { engine ->
                if (engine != null) {
                    MfaHost(engine = engine, onLeave = viewModel::leaveSetUp, configuration = setUpConfiguration)
                } else {
                    AnimatedContent(
                        targetState = state,
                        contentKey = { it.transitionIdentity },
                        transitionSpec = {
                            stepTransition(isForward = targetState.navigationDepth >= initialState.navigationDepth)
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "signupState",
                    ) { shown ->
                        val isCurrent = shown.transitionIdentity == state.transitionIdentity
                        SignupScreen(
                            state = shown,
                            send = send,
                            onBack = onBack,
                            onLogIn = onLogIn,
                            typedCountry = Country.countries.getOrNull(typedCountry),
                            onCountryTyped = { typedCountry = Country.countries.indexOf(it) },
                            password = rememberShownPassword(viewModel.typedPassword, isCurrent),
                            onPasswordChange = viewModel::onPasswordTyped,
                        )
                    }
                }
            }
        }
        // Last, so it is over the screen and its bar. Clears only the toast that went: one set in the same moment stays.
        Auth0ToastHost(message = toast, onDismiss = { gone -> if (toast == gone) verifiedKind = null })
    }
}

/**
 * The words and screens the app set for MFA, drawn by the library: a sign-up's set-up has no headless way to draw it, so a
 * headless configuration is drawn as the standard one rather than as nothing.
 */
internal fun MfaConfiguration.forSignup(): MfaConfiguration =
    if (presentation is MfaPresentation.Standard) this else MfaConfiguration(messages, screens)

/**
 * What the host does for one [SignupEffect]. The app is told its account was created only after [onAuthenticated]
 * returned, so when that throws, as an app's own failure to save may, [onAccountCreated] is not called.
 */
internal fun SignupEffect.handle(
    onAuthenticated: (Credentials) -> Unit,
    onAccountCreated: () -> Unit,
    onVerified: (SignupKind) -> Unit,
    onShowPasskeySheet: (String) -> Unit,
    onExit: () -> Unit,
) {
    when (this) {
        is SignupEffect.SignedIn -> onAuthenticated(credentials)
        is SignupEffect.AccountCreated -> {
            onAuthenticated(credentials)
            onAccountCreated()
        }
        is SignupEffect.Verified -> onVerified(kind)
        is SignupEffect.ShowPasskeySheet -> onShowPasskeySheet(requestJson)
        SignupEffect.Exit -> onExit()
    }
}

/**
 * Shows the passkey sheet for [requestJson] with [activity], and tells the sign-up how it ended. It runs in the screen's
 * own scope, so when the screen goes away with the sheet open (a rotation, say) the request is cancelled with it, and the
 * sign-up is told the sheet was cancelled rather than left waiting for an answer that can't come: the screen is as it
 * was, with no message, as the user did nothing. A sign-up that was left by then ignores the answer.
 */
internal suspend fun SignupViewModel.showPasskeySheet(activity: Activity?, requestJson: String) = answerSheet(
    activity = activity,
    withoutActivity = PasskeyCreation.NotCreated(IllegalStateException("The passkey sheet needs an Activity")),
    whenCancelled = { PasskeyCreation.Cancelled },
    answer = { send(SignupIntent.PasskeyAnswered(it)) },
) { createPasskey(it, requestJson).also(::logEnding) }

/** Only the class of the cause is logged: what it says can come from the system, and from the offer. */
private fun logEnding(creation: PasskeyCreation) {
    when (creation) {
        is PasskeyCreation.Created, PasskeyCreation.Cancelled -> Unit
        is PasskeyCreation.NotCreated ->
            Logger.d(SHEET_TAG, "The passkey sheet closed or failed (${creation.cause.javaClass.name})")
        is PasskeyCreation.Unavailable ->
            Logger.w(SHEET_TAG, "No passkey can be created here (${creation.cause.javaClass.name})")
    }
}

private const val SHEET_TAG = "EmbeddedSignup"

/**
 * The sign-up is left when this leaves the composition, so the next visit starts a new one. A rotation also leaves it,
 * but the same sign-up is drawn again, so it is not left then.
 */
@Composable
private fun LeaveWhenDisposed(viewModel: SignupViewModel) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(viewModel) {
        onDispose {
            if (activity?.isChangingConfigurations != true) viewModel.send(SignupIntent.Leave)
        }
    }
}

/** The screen for [state]; input goes back through [send]. */
@Composable
private fun SignupScreen(
    state: SignupState,
    send: (SignupIntent) -> Unit,
    onBack: () -> Unit,
    onLogIn: (() -> Unit)?,
    typedCountry: Country?,
    onCountryTyped: (Country) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
) {
    when (state) {
        // Drawn alike, so the first frame, before Start, is already the spinner.
        SignupState.Idle, SignupState.Loading, is SignupState.Creating -> FlowLoadingScreen()

        is SignupState.Form -> if (state.entryKind == null) {
            SignupFormScreen(
                draft = state.draft,
                isSubmitting = state.isSubmitting,
                error = state.error,
                returnedFrom = state.leftScreen?.identifier?.kind,
                typedCountry = typedCountry,
                onCountryTyped = onCountryTyped,
                onContinue = { send(SignupIntent.SubmitForm(it)) },
            )
        } else {
            // One kind on its own screen: the only one the sign-up asks for, or the one the server asks for again.
            val kind = state.entryKind
            val value = state.draft.valueOf(kind)
            val error = state.error?.takeIf { it.kind == kind }?.error?.text(kind)
            when (kind) {
                SignupKind.Email -> LoginEmailScreen(
                    email = value,
                    isLoading = state.isSubmitting,
                    errorMessage = error,
                    isEntry = true,
                    role = EntryRole.SignUp(onLogIn),
                    onContinue = { send(SignupIntent.SubmitForm(listOf(SignupIdentifier(kind, it)))) },
                )

                SignupKind.Phone -> LoginPhoneScreen(
                    phone = value,
                    country = typedCountry.keptFor(value),
                    isLoading = state.isSubmitting,
                    errorMessage = error,
                    isEntry = true,
                    role = EntryRole.SignUp(onLogIn),
                    onContinue = { number, country ->
                        onCountryTyped(country)
                        send(SignupIntent.SubmitForm(listOf(SignupIdentifier(kind, number))))
                    },
                )
            }
        }

        is SignupState.Delivery -> CodeDeliveryScreen(
            sentTo = state.challenge.shownFor(state.identifier),
            ways = state.challenge.deliveries,
            onContinue = { send(SignupIntent.ChooseDelivery(it)) },
            sentToFontFeatures = state.challenge.fontFeatures,
            isLoading = state.isSubmitting,
            errorMessage = state.error?.text(state.identifier.kind),
            onEdit = onBack,
            pinActionsToBottom = true,
        )

        is SignupState.Code -> LoginCodeScreen(
            title = stringResource(state.identifier.kind.codeTitle),
            fieldLabel = stringResource(state.identifier.kind.codeLabel),
            subtitle = stringResource(
                if (state.delivery == PhoneDeliveryMethod.VOICE) {
                    R.string.embedded_signup_code_called
                } else {
                    R.string.embedded_signup_code_sent_to
                },
                state.challenge.shownFor(state.identifier),
            ),
            subtitleFontFeatures = state.challenge.fontFeatures,
            // The spinner stays on Verify while the account is made, and while the next identifier is sent.
            isLoading = state.phase == CodePhase.Verifying || state.phase == CodePhase.SendingNext,
            isResending = state.phase == CodePhase.Resending,
            resendSecondsLeft = state.resendSecondsLeft,
            errorMessage = if (state.showsExpired) {
                stringResource(R.string.embedded_signup_error_code_expired_phone)
            } else {
                state.error?.text(state.identifier.kind)
            },
            needsNewCode = state.isExpired,
            onVerify = { send(SignupIntent.SubmitCode(it)) },
            onEdit = onBack,
            onResend = { send(SignupIntent.Resend) },
            resendTitle = stringResource(state.delivery.resendTitleRes),
        )

        // "Try again" sends the account again full screen, as it does without a password.
        is SignupState.Password -> if (state.isRetrying) {
            FlowLoadingScreen()
        } else {
            val account = state.draft.account
            SignupPasswordScreen(
                account = account?.value.orEmpty(),
                rules = state.rules,
                isRequired = state.isRequired,
                password = password,
                onPasswordChange = onPasswordChange,
                onCreateAccount = { send(SignupIntent.SubmitPassword(it)) },
                onContinueWithout = { send(SignupIntent.ContinueWithoutPassword) },
                isCreating = state.isCreating,
                isContinuingWithout = state.isContinuingWithout,
                errorMessage = state.error?.text(account?.kind ?: SignupKind.Email),
            )
        }

        is SignupState.Passkey -> {
            val account = state.draft.account
            SignupPasskeyScreen(
                account = account?.value.orEmpty(),
                onCreatePasskey = { send(SignupIntent.CreatePasskey) },
                // A required passkey has no way around.
                onContinueWithout = if (state.canSkip) {
                    { send(SignupIntent.ContinueWithoutPasskey) }
                } else {
                    null
                },
                canCreate = state.canCreate,
                isCreating = state.isCreating,
                isContinuingWithout = state.isContinuingWithout,
                errorMessage = state.error?.text(
                    account?.kind ?: SignupKind.Email,
                    isPasskeyRequired = !state.canSkip,
                ),
            )
        }

        SignupState.Authenticated -> LoginSuccessScreen()

        SignupState.Unavailable -> FlowErrorScreen(
            onRetry = onBack,
            message = stringResource(R.string.embedded_signup_unavailable_message),
            title = stringResource(R.string.embedded_signup_unavailable_title),
            actionTitle = stringResource(R.string.embedded_login_go_back),
        )

        is SignupState.Failed -> FlowErrorScreen(
            onRetry = { send(SignupIntent.Retry) },
            message = state.error.text(),
            title = stringResource(R.string.embedded_signup_error_title),
            // With nothing to go back to the sign-up is over, and only a new one helps.
            actionTitle = stringResource(
                if (state.retry == null) R.string.embedded_signup_start_over else R.string.try_again,
            ),
        )
    }
}

/**
 * [password] while the screen [isCurrent]; once it is leaving, what it last showed. The ViewModel empties the password
 * as soon as the password screen is left, and the screen fading out mustn't empty its field and untick its rules.
 * A plain holder, not snapshot state: nothing redraws when it changes.
 */
@Composable
private fun rememberShownPassword(password: String, isCurrent: Boolean): String {
    val shown = remember { ShownPassword(password) }
    if (isCurrent) shown.value = password
    return shown.value
}

private class ShownPassword(var value: String)

/** What the code screen is titled and its field labelled, by what is being verified. */
private val SignupKind.codeTitle: Int
    get() = when (this) {
        SignupKind.Email -> R.string.embedded_signup_code_title_email
        SignupKind.Phone -> R.string.embedded_signup_code_title_phone
    }

private val SignupKind.codeLabel: Int
    get() = when (this) {
        SignupKind.Email -> R.string.embedded_signup_code_label_email
        SignupKind.Phone -> R.string.embedded_signup_code_label_phone
    }

/** The toast over the next identifier's screen, once this kind's code is accepted. */
private val SignupKind.verifiedToast: Int
    get() = when (this) {
        SignupKind.Email -> R.string.embedded_signup_toast_email_verified
        SignupKind.Phone -> R.string.embedded_signup_toast_phone_verified
    }

/** No country has been typed with yet. */
private const val NO_COUNTRY = -1

/**
 * The country the number was typed with, while the field holds that number (it starts with the country's dial code);
 * otherwise null, and the phone screen picks one from the number itself.
 */
internal fun Country?.keptFor(number: String): Country? =
    this?.takeIf { number.isNotEmpty() && number.startsWith(it.phoneCode) }

/**
 * Where the code goes, to show: the number as the server hid it, with every hidden digit drawn alike, else what the user
 * typed (an email always, since the server hides nothing there).
 */
internal fun SignupChallenge.shownFor(typed: SignupIdentifier): String = sentTo?.forDisplay() ?: typed.value

/**
 * The code screen says the code expired, when no other error is shown. The line is gone while a new code is on its way,
 * and back if that fails and the user tries again.
 */
internal val SignupState.Code.showsExpired: Boolean
    get() = isExpired && error == null && phase == CodePhase.Ready

/** The hidden digits of a number the server hid are drawn alike only with the font's contextual alternates off. */
private val SignupChallenge.fontFeatures: String?
    get() = NO_CONTEXTUAL_ALTERNATES.takeIf { sentTo != null }

/**
 * Names the screen and ignores its data, so a data-only change doesn't animate. An entry screen is named for its kind,
 * as a code screen is, so the next one is a new screen: what was typed, focus and scroll don't carry over.
 */
internal val SignupState.transitionIdentity: String
    get() = when (this) {
        SignupState.Idle, SignupState.Loading, is SignupState.Creating -> "loading"
        is SignupState.Password -> if (isRetrying) "loading" else "password"
        is SignupState.Passkey -> "passkey"
        is SignupState.Form -> entryKind?.let { "entry:${it.name}" } ?: "form"
        is SignupState.Delivery -> "delivery"
        is SignupState.Code -> "code:${identifier.kind.name}"
        SignupState.Authenticated -> "authenticated"
        SignupState.Unavailable -> "unavailable"
        is SignupState.Failed -> "failed"
    }

/**
 * Compared across a change: deeper pushes, shallower pops. Each identifier owns two steps, its choice of how to get the
 * code and its code screen, in the order the identifiers are sent, so going on to the next identifier slides forward.
 * The password comes after them all, and the passkey after the password.
 */
internal val SignupState.navigationDepth: Int
    get() = when (this) {
        SignupState.Idle, SignupState.Loading, is SignupState.Creating -> 0
        is SignupState.Form -> 1
        is SignupState.Delivery -> 2 * (draft.position(identifier.kind) + 1)
        is SignupState.Code -> 2 * (draft.position(identifier.kind) + 1) + 1
        // After every identifier's two steps; drawn as the spinner while "Try again" sends it again.
        is SignupState.Password -> if (isRetrying) 0 else 2 * (draft.roles.all.size + 1)
        is SignupState.Passkey -> 2 * (draft.roles.all.size + 1) + 1
        SignupState.Authenticated, SignupState.Unavailable, is SignupState.Failed -> Int.MAX_VALUE
    }

private fun SignupDraft.position(kind: SignupKind): Int = roles.all.indexOf(kind).coerceAtLeast(0)
