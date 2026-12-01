package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ToastBehaviorTest {

    // region hold

    @Test
    fun `hold - a one-line message - rests 4 seconds`() {
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = false)).isEqualTo(4.seconds)
    }

    @Test
    fun `hold - a message that takes a second line - rests 1 second more`() {
        assertThat(ToastBehavior.hold(wraps = true, screenReaderRunning = false)).isEqualTo(5.seconds)
    }

    @Test
    fun `hold - a screen reader is running - rests at least 6 seconds, so it can be heard`() {
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = true)).isEqualTo(6.seconds)
        assertThat(ToastBehavior.hold(wraps = true, screenReaderRunning = true)).isEqualTo(6.seconds)
    }

    @Test
    fun `hold - a screen reader is running and the app asked for longer - keeps the longer time`() {
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = true, duration = 10.seconds))
            .isEqualTo(10.seconds)
    }

    @Test
    fun `hold - the app set a time - uses it as it is, whatever the length of the message`() {
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = false, duration = 2.seconds))
            .isEqualTo(2.seconds)
        assertThat(ToastBehavior.hold(wraps = true, screenReaderRunning = false, duration = 2.seconds))
            .isEqualTo(2.seconds)
    }

    @Test
    fun `hold - the app set a time below zero - counts as zero`() {
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = false, duration = (-3).seconds))
            .isEqualTo(Duration.ZERO)
    }

    @Test
    fun `hold - the app set a time above a minute, or forever - is kept to a minute`() {
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = false, duration = 90.seconds))
            .isEqualTo(60.seconds)
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = false, duration = Duration.INFINITE))
            .isEqualTo(60.seconds)
    }

    @Test
    fun `hold - the app set zero while a screen reader is running - still rests 6 seconds`() {
        assertThat(ToastBehavior.hold(wraps = false, screenReaderRunning = true, duration = Duration.ZERO))
            .isEqualTo(6.seconds)
    }

    // endregion

    // region swipe

    @Test
    fun `swipe - a toast at the top - goes with an upward swipe of 24 or more`() {
        assertThat(ToastBehavior.shouldDismiss((-24).dp, Auth0ToastEdge.Top)).isTrue()
        assertThat(ToastBehavior.shouldDismiss((-80).dp, Auth0ToastEdge.Top)).isTrue()
    }

    @Test
    fun `swipe - a toast at the top - stays for a short swipe, or one the other way`() {
        assertThat(ToastBehavior.shouldDismiss((-23.9).dp, Auth0ToastEdge.Top)).isFalse()
        assertThat(ToastBehavior.shouldDismiss(0.dp, Auth0ToastEdge.Top)).isFalse()
        assertThat(ToastBehavior.shouldDismiss(80.dp, Auth0ToastEdge.Top)).isFalse()
    }

    @Test
    fun `swipe - a toast at the bottom - goes with a downward swipe of 24 or more, and no other`() {
        assertThat(ToastBehavior.shouldDismiss(24.dp, Auth0ToastEdge.Bottom)).isTrue()
        assertThat(ToastBehavior.shouldDismiss(23.9.dp, Auth0ToastEdge.Bottom)).isFalse()
        assertThat(ToastBehavior.shouldDismiss((-80).dp, Auth0ToastEdge.Bottom)).isFalse()
    }

    @Test
    fun `swipe - no edge given - is the top`() {
        assertThat(ToastBehavior.shouldDismiss((-30).dp)).isTrue()
        assertThat(ToastBehavior.shouldDismiss(30.dp)).isFalse()
    }

    @Test
    fun `pull - a toast at the top - follows the finger up, and does not move down`() {
        assertThat(ToastBehavior.pull((-10).dp, Auth0ToastEdge.Top)).isEqualTo((-10).dp)
        assertThat(ToastBehavior.pull(10.dp, Auth0ToastEdge.Top)).isEqualTo(0.dp)
    }

    @Test
    fun `pull - a toast at the bottom - follows the finger down, and does not move up`() {
        assertThat(ToastBehavior.pull(10.dp, Auth0ToastEdge.Bottom)).isEqualTo(10.dp)
        assertThat(ToastBehavior.pull((-10).dp, Auth0ToastEdge.Bottom)).isEqualTo(0.dp)
    }

    // endregion

    // region motion and layout

    @Test
    fun `slide - comes in from past its own edge, 16 dp`() {
        assertThat(ToastBehavior.slideOffset(Auth0ToastEdge.Top)).isEqualTo((-16).dp)
        assertThat(ToastBehavior.slideOffset(Auth0ToastEdge.Bottom)).isEqualTo(16.dp)
    }

    @Test
    fun `motion - fades in over 250 ms and out over 200 ms, as designed`() {
        assertThat(ToastBehavior.appearDuration).isEqualTo(250.milliseconds)
        assertThat(ToastBehavior.disappearDuration).isEqualTo(200.milliseconds)
    }

    @Test
    fun `lines - one, or two at most, and only a second line is a wrap`() {
        assertThat(ToastBehavior.MAX_LINES).isEqualTo(2)
        assertThat(ToastBehavior.wraps(lineCount = 0)).isFalse()
        assertThat(ToastBehavior.wraps(lineCount = 1)).isFalse()
        assertThat(ToastBehavior.wraps(lineCount = 2)).isTrue()
    }

    // endregion
}
