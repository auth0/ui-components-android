package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.theme.Auth0Theme
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A toast that is coming in starts at this opacity, as in the design ("Entering: 16pt above, 50% opacity"). */
private const val ENTERING_ALPHA = 0.5f

/**
 * Shows [message] as a toast over the screen, and tells the app through [onDismiss] when it goes away.
 *
 * Call it last inside a `Box` that fills the screen, over the content (it is a `BoxScope` function: it covers the box
 * without making it bigger, and will not compile anywhere else): the toast sits at the top by default, 8 dp below the
 * status bar, over the content, which it never moves. Pass [Auth0ToastEdge.Bottom] to show it at the bottom instead,
 * above the keyboard and the navigation bar; it then comes in from below, and a swipe down dismisses it. A message can
 * choose its own edge, which wins over this one. The host keeps clear of the system bars and the keyboard itself, so
 * inside a `Scaffold` put it in the content with `Modifier.consumeWindowInsets(innerPadding)` on the parent, or outside
 * the `Scaffold`, so what the padding already covers is not added twice.
 *
 * Only one shows at a time, so a new message replaces the current one. It slides in and fades in over 250 ms, rests
 * 4 s (1 s more for a second line, at least 6 s while TalkBack is running, and as long as the system's "Time to take
 * action" setting asks), then fades out over 200 ms. A swipe toward its edge dismisses it early, and so does TalkBack's
 * "Dismiss" action. With animations turned off in the system settings it appears without motion. A message can set its
 * own look ([Auth0ToastStyle]) and its own resting time.
 *
 * The toast belongs to the screen it is shown on: it goes when that screen leaves the composition, and doesn't come back
 * with it. Set the message on the screen the user lands on (the one after a navigation, or after a sheet closes), not on
 * the one they are leaving, which would never show it. A rotation is not leaving: a message the app still holds (in a
 * `ViewModel`, say) is shown again, from the start, once the screen is rebuilt.
 *
 * TalkBack announces the message, and focus stays where it was.
 *
 * Create an [Auth0ToastMessage] in an event handler, as below, not while composing: each one is a new toast, so one
 * made in the composition would be a new toast on every recomposition.
 *
 * ```kotlin
 * var toast by remember { mutableStateOf<Auth0ToastMessage?>(null) }
 *
 * Box(Modifier.fillMaxSize()) {
 *     Content(onVerified = { toast = Auth0ToastMessage("Phone number verified") })
 *     Auth0ToastHost(
 *         message = toast,
 *         // Clears only the toast that went: one set in the same moment stays.
 *         onDismiss = { gone -> if (toast == gone) toast = null },
 *     )
 * }
 * ```
 *
 * @param message The toast to show, or null for none.
 * @param onDismiss The toast went away: it rested its time, was swiped, dismissed by TalkBack, or its screen left. The
 * host stops drawing it either way; the app clears [message] here so it doesn't keep it.
 * @param edge The edge of the screen toasts appear at when their message doesn't set one: top (the default) or bottom.
 */
@Composable
public fun BoxScope.Auth0ToastHost(
    message: Auth0ToastMessage?,
    onDismiss: (Auth0ToastMessage) -> Unit,
    modifier: Modifier = Modifier,
    edge: Auth0ToastEdge = Auth0ToastEdge.Top,
) {
    val scope = rememberCoroutineScope()
    val shown by rememberUpdatedState(message)
    val dismissed by rememberUpdatedState(onDismiss)
    // The toast that went, so it stays gone even if the app doesn't clear it.
    var goneId by remember { mutableStateOf<Long?>(null) }
    val adjustHold = rememberRecommendedHold()
    val activity = LocalContext.current.findActivity()
    // Holds the app's own state, not this composable's, and only clears the toast that went, never one that replaced it.
    val presenter = remember {
        ToastPresenter(scope, adjustHold = adjustHold, onFinished = { id ->
            goneId = id
            shown?.takeIf { it.id == id }?.let(dismissed)
        })
    }

    DisposableEffect(presenter) {
        onDispose {
            // A rotation rebuilds the screen but is not the user leaving it: the app still holds the message, and the new
            // host shows it again.
            if (activity?.isChangingConfigurations != true) presenter.hostDisappeared()
        }
    }
    val screenReaderRunning by rememberScreenReaderRunning()
    LaunchedEffect(screenReaderRunning) { presenter.screenReaderChanged(screenReaderRunning) }
    LaunchedEffect(message) {
        // The app cleared it, so the same message may be shown again.
        if (message == null) goneId = null
        presenter.sync(message)
    }

    val density = LocalDensity.current
    // Each toast sits at its own edge, so one that is replaced fades out where it was. Nothing is drawn, and no touch is
    // taken, where there is no toast.
    AnimatedContent(
        targetState = message?.takeIf { it.id != goneId },
        modifier = modifier.matchParentSize(),
        transitionSpec = { toastTransition(target = targetState, defaultEdge = edge, density = density) },
        label = "toast",
    ) { toast ->
        if (toast != null) ToastPlacement(toast, toast.resolvedEdge(edge), presenter)
    }
}

/**
 * In: slide in from the edge and fade. Out: fade. With animations turned off in the system settings, Compose runs
 * every animation to its end at once, so the toast simply appears.
 */
private fun toastTransition(
    target: Auth0ToastMessage?,
    defaultEdge: Auth0ToastEdge,
    density: Density,
): ContentTransform {
    val appearMillis = ToastBehavior.appearDuration.inWholeMilliseconds.toInt()
    val disappearMillis = ToastBehavior.disappearDuration.inWholeMilliseconds.toInt()
    val fadeOut = fadeOut(tween(disappearMillis, easing = FastOutLinearInEasing))
    val enter = if (target == null) {
        EnterTransition.None
    } else {
        val from = with(density) { ToastBehavior.slideOffset(target.resolvedEdge(defaultEdge)).roundToPx() }
        fadeIn(initialAlpha = ENTERING_ALPHA, animationSpec = tween(appearMillis, easing = LinearOutSlowInEasing)) +
            slideInVertically(tween(appearMillis, easing = LinearOutSlowInEasing)) { from }
    }
    // The toast is placed by the host, not sized by it, so the container has no size to animate.
    return ContentTransform(targetContentEnter = enter, initialContentExit = fadeOut, sizeTransform = null)
}

/** One toast at its edge, with its drag, its announcement and TalkBack's way to dismiss it. */
@Composable
private fun ToastPlacement(message: Auth0ToastMessage, edge: Auth0ToastEdge, presenter: ToastPresenter) {
    val dimensions = Auth0Theme.dimensions
    val scope = rememberCoroutineScope()
    val dismissLabel = stringResource(R.string.auth0_toast_dismiss)

    // How far the finger has pulled the toast toward its edge. Eased back to 0 when the drag ends short of dismissing.
    var pullPx by remember(message.id) { mutableFloatStateOf(0f) }

    val isTop = edge == Auth0ToastEdge.Top
    val insetSide = if (isTop) WindowInsetsSides.Top else WindowInsetsSides.Bottom
    val gap = dimensions.spacingXs
    Box(
        modifier = Modifier
            .fillMaxSize()
            // Clear of the status bar, or of the keyboard and the navigation bar, then the design's 8 dp.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(insetSide))
            .padding(horizontal = dimensions.spacingMd)
            .padding(top = if (isTop) gap else 0.dp, bottom = if (isTop) 0.dp else gap),
        contentAlignment = if (isTop) Alignment.TopCenter else Alignment.BottomCenter,
    ) {
        ToastContent(
            text = message.text,
            style = message.style,
            modifier = Modifier
                .offset { IntOffset(0, pullPx.roundToInt()) }
                .pointerInput(message.id, edge) {
                    var travelled = 0f
                    var easeBack: Job? = null
                    val easeBackToRest = {
                        easeBack = scope.launch {
                            animate(
                                initialValue = pullPx,
                                targetValue = 0f,
                                animationSpec = tween(
                                    ToastBehavior.appearDuration.inWholeMilliseconds.toInt(),
                                    easing = LinearOutSlowInEasing,
                                ),
                            ) { value, _ -> pullPx = value }
                        }
                    }
                    try {
                        detectVerticalDragGestures(
                            onDragStart = {
                                // From where the toast is, so a grab while it eases back doesn't make it jump.
                                easeBack?.cancel()
                                travelled = pullPx
                                presenter.dragChanged(active = true, id = message.id)
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                travelled += dragAmount
                                pullPx = ToastBehavior.pull(travelled.toDp(), edge).toPx()
                            },
                            onDragEnd = {
                                val translation = travelled.toDp()
                                presenter.dragEnded(message.id, translation, edge)
                                presenter.dragChanged(active = false, id = message.id)
                                // A toast that is going keeps where the finger left it while it fades.
                                if (!ToastBehavior.shouldDismiss(translation, edge)) easeBackToRest()
                            },
                            onDragCancel = {
                                presenter.dragChanged(active = false, id = message.id)
                                easeBackToRest()
                            },
                        )
                    } finally {
                        // The gesture itself was cancelled mid-drag (its keys changed): the toast must not go on
                        // waiting for a finger that is gone.
                        presenter.dragChanged(active = false, id = message.id)
                    }
                }
                .semantics {
                    // Announced when it appears, without moving focus, and after what is being said: a toast is news
                    // of something done, not an alert.
                    liveRegion = LiveRegionMode.Polite
                    // Without a swipe: the "Dismiss" action TalkBack and Switch Access list.
                    dismiss(dismissLabel) {
                        presenter.dismiss(message.id)
                        true
                    }
                },
            onLineCount = { presenter.measured(ToastBehavior.wraps(it), message.id) },
        )
    }
}
