package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * How long a toast stays and when a swipe dismisses it, as plain rules a test can read.
 *
 * [ToastPresenter] runs these rules over time; the host only draws.
 */
internal object ToastBehavior {

    /** The toast slides in by this much as it fades in. Skipped when the user has turned animations off. */
    val slideDistance: Dp = 16.dp

    /** Time to fade in. */
    val appearDuration: Duration = 250.milliseconds

    /** Time to fade out. */
    val disappearDuration: Duration = 200.milliseconds

    /** Time a one-line toast rests, once it is in. */
    val baseHold: Duration = 4.seconds

    /** Time added when the message takes a second line. */
    val extraHoldForSecondLine: Duration = 1.seconds

    /** While a screen reader is running a toast rests at least this long, so it can be heard. */
    val screenReaderHold: Duration = 6.seconds

    /** The longest a toast rests, whatever the app asks for. A success message that never leaves has no place here. */
    val maxHold: Duration = 60.seconds

    /** A toast is one line, two at most. */
    const val MAX_LINES = 2

    /** How far the user drags the toast toward its edge to dismiss it early. */
    val swipeDismissDistance: Dp = 24.dp

    /**
     * Time the toast rests, from when it is fully in to when it starts to fade out.
     *
     * [duration] is the app's own time for this toast, used as it is whatever the length of the message. Without one, a
     * toast rests 4 s, and 1 s more when the message wraps. Whatever was asked for is kept between 0 and [maxHold]
     * (a negative one counts as 0, and [Duration.INFINITE] as [maxHold]), and while a screen reader is running a toast
     * rests at least 6 s, so the announcement can be heard.
     */
    fun hold(wraps: Boolean, screenReaderRunning: Boolean, duration: Duration? = null): Duration {
        val natural = baseHold + if (wraps) extraHoldForSecondLine else Duration.ZERO
        val hold = (duration ?: natural).coerceIn(Duration.ZERO, maxHold)
        return if (screenReaderRunning) maxOf(hold, screenReaderHold) else hold
    }

    /**
     * Whether a drag that has moved [swipe] vertically (negative is up) dismisses the toast: a swipe up for a
     * toast at the top, down for one at the bottom, back the way it came.
     */
    fun shouldDismiss(swipe: Dp, edge: Auth0ToastEdge = Auth0ToastEdge.Top): Boolean = when (edge) {
        Auth0ToastEdge.Top -> swipe <= -swipeDismissDistance
        Auth0ToastEdge.Bottom -> swipe >= swipeDismissDistance
    }

    /** How far the finger has pulled the toast toward its edge, as the offset to draw it at. */
    fun pull(translation: Dp, edge: Auth0ToastEdge): Dp = when (edge) {
        Auth0ToastEdge.Top -> minOf(0.dp, translation)
        Auth0ToastEdge.Bottom -> maxOf(0.dp, translation)
    }

    /** Where the toast comes in from, and goes back to: out past the screen's edge it rests at. */
    fun slideOffset(edge: Auth0ToastEdge): Dp = when (edge) {
        Auth0ToastEdge.Top -> -slideDistance
        Auth0ToastEdge.Bottom -> slideDistance
    }

    /** Whether the message needs a second line. The text reports its own line count, so no copy of it is measured. */
    fun wraps(lineCount: Int): Boolean = lineCount > 1
}
