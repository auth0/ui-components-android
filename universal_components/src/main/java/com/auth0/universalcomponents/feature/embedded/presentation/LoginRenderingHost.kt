package com.auth0.universalcomponents.feature.embedded.presentation

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginScreenFrame
import com.auth0.universalcomponents.feature.mfachallenge.MfaConfiguration
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaErrorHandling
import com.auth0.universalcomponents.feature.mfachallenge.MfaPresentation
import com.auth0.universalcomponents.feature.mfachallenge.MfaStepStream
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaEngine
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaForegroundEffect
import com.auth0.universalcomponents.feature.mfachallenge.presentation.isShowingNewRecoveryCode
import com.auth0.universalcomponents.feature.mfachallenge.presentation.mirror
import com.auth0.universalcomponents.presentation.ui.utils.ObserveAsEvents
import com.auth0.universalcomponents.presentation.ui.utils.SecureWindow
import com.auth0.universalcomponents.presentation.ui.utils.stepTransition
import com.auth0.universalcomponents.utils.PasskeySignIn
import com.auth0.universalcomponents.utils.findActivity
import com.auth0.universalcomponents.utils.getPasskey
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Draws the ViewModel's step, animates screen changes and owns the navigation bar and the one Back handler. During MFA
 * it places [MfaHost] inside its frame (unless the app draws MFA itself, headless). It only draws: moving into and out
 * of MFA is the ViewModel's, so nothing depends on a screen being on show. [onSignUp], when the app offers sign-up,
 * opens it from the link on the first screen.
 */
@Composable
internal fun LoginRenderingHost(
    viewModel: LoginFlowViewModel,
    onAuthenticated: (Credentials) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    onMfaError: (MfaError) -> MfaErrorHandling = { MfaErrorHandling.NotHandled },
    mfa: MfaConfiguration = MfaConfiguration(),
    onSignUp: (() -> Unit)? = null,
) {
    val step by viewModel.loginState.collectAsStateWithLifecycle()
    val engine = (step as? LoginState.Mfa)?.engine
    val currentOnAuthenticated by rememberUpdatedState(onAuthenticated)
    val currentOnExit by rememberUpdatedState(onExit)
    val currentOnMfaError by rememberUpdatedState(onMfaError)

    // The passkey sheet needs the Activity itself, as it is when the sheet is asked for: a rotation replaces it.
    val currentActivity by rememberUpdatedState(LocalContext.current.findActivity())
    val sheetScope = rememberCoroutineScope()
    LaunchedEffect(viewModel) { viewModel.send(LoginIntent.Start) }
    // Keyed on the ViewModel: a new sign-in (another connection, preference or sign-up setting) has events of its own.
    ObserveAsEvents(viewModel.events, key1 = viewModel) { event ->
        when (event) {
            is LoginEvent.Authenticated -> currentOnAuthenticated(event.credentials)
            is LoginEvent.MfaFailed -> viewModel.send(LoginIntent.MfaErrorAnswered(currentOnMfaError(event.error)))
            // Not awaited: the sheet must not hold the collector, which stops while the screen is stopped.
            is LoginEvent.ShowPasskeySheet ->
                sheetScope.launch { viewModel.showPasskeySheet(currentActivity, event.requestJson) }
        }
    }

    MfaForegroundEffect(engine)
    (mfa.presentation as? MfaPresentation.Headless)?.let { PublishToStream(it.stream, viewModel, engine) }

    val onBack: () -> Unit = remember(viewModel) { { if (!viewModel.goBack()) currentOnExit() } }
    BackHandler(onBack = onBack)

    val currentOnSignUp by rememberUpdatedState(onSignUp)
    val offersSignUp = onSignUp != null
    val context = remember(viewModel, mfa, offersSignUp) {
        RenderContext(
            dispatch = viewModel::send,
            back = onBack,
            mfa = mfa,
            typedPassword = viewModel.typedPassword,
            onSignUp = if (offersSignUp) {
                {
                    viewModel.send(LoginIntent.OpenSignUp)
                    currentOnSignUp?.invoke()
                }
            } else {
                null
            },
        )
    }
    // The typed password goes with its screen. A rotation draws the same screen again, so it keeps it.
    val isOnPassword = step is LoginState.CollectPassword
    LaunchedEffect(isOnPassword) { if (!isOnPassword) viewModel.typedPassword.value = "" }

    // The new recovery code is a live secret, so the window is kept out of screenshots while it is on show. Here and not
    // in MfaHost, so a headless app, which draws no MfaHost, is covered too.
    if (engine.isShowingNewRecoveryCode()) SecureWindow()
    val screen = plan(step)
    LoginScreenFrame(
        onBack = onBack,
        modifier = modifier,
        title = if (screen.hasBarTitle) stringResource(R.string.embedded_login_title) else "",
        isBackEnabled = !step.isBusy,
    ) {
        AnimatedContent(
            targetState = screen,
            contentKey = { it.transitionIdentity },
            transitionSpec = {
                if (initialState.isSiblingOf(targetState)) {
                    // The code and the password of one person swap in place, rather than pushing one another aside.
                    fadeIn() togetherWith fadeOut()
                } else {
                    stepTransition(isForward = targetState.navigationDepth >= initialState.navigationDepth)
                }
            },
            modifier = Modifier.fillMaxSize(),
            label = "loginState",
        ) { plan ->
            LoginRenderer(plan, context)
        }
    }
}

/**
 * Mirrors MFA into a headless app's [stream]: the step to draw while MFA runs (null otherwise), and how it ended.
 * The step is cleared when this leaves the composition, so a stale step is never left behind.
 */
@Composable
private fun PublishToStream(stream: MfaStepStream, viewModel: LoginFlowViewModel, engine: MfaEngine?) {
    LaunchedEffect(stream, engine) {
        if (engine == null) {
            stream.showStep(null)
        } else {
            stream.mirror(engine, onLeave = { viewModel.send(LoginIntent.LeaveMfa) })
        }
    }
    LaunchedEffect(stream, viewModel) { viewModel.mfaResult.collect(stream::finish) }
    DisposableEffect(stream) { onDispose { stream.showStep(null) } }
}

/**
 * Shows the passkey sheet for [requestJson] with [activity], and tells the sign-in how it ended. It runs in the screen's own
 * scope, so when the screen goes away with the sheet open (a rotation, say) the request is cancelled with it, and the
 * sign-in is told the sheet closed rather than left waiting for an answer that can't come.
 */
internal suspend fun LoginFlowViewModel.showPasskeySheet(activity: Activity?, requestJson: String) {
    val answer = try {
        activity?.let { getPasskey(it, requestJson) }
            ?: PasskeySignIn.Failed(IllegalStateException("The passkey sheet needs an Activity"))
    } catch (cancelled: CancellationException) {
        send(LoginIntent.PasskeyAnswered(PasskeySignIn.Cancelled))
        throw cancelled
    }
    send(LoginIntent.PasskeyAnswered(answer))
}
