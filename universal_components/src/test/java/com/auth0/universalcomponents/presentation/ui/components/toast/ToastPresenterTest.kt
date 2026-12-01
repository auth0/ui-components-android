package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The life of a toast, on a clock the test moves itself: nothing here waits for real. */
@OptIn(ExperimentalCoroutinesApi::class)
class ToastPresenterTest {

    /** A presenter that records every toast it clears from the app. */
    private class Harness(scope: CoroutineScope, adjustHold: (Duration) -> Duration = { it }) {
        val cleared = mutableListOf<Long>()

        /** What else the app does when a toast is cleared: a test sets it. */
        var onCleared: (Long) -> Unit = {}
        val presenter = ToastPresenter(scope, adjustHold = adjustHold, onFinished = { id ->
            cleared += id
            onCleared(id)
        })
    }

    /** Moves the clock, and lets everything that is due run, including what is due exactly then. */
    private fun TestScope.pass(time: Duration) {
        advanceTimeBy(time)
        runCurrent()
    }

    private fun TestScope.show(harness: Harness, message: Auth0ToastMessage?) {
        harness.presenter.sync(message)
        runCurrent()
    }

    // region resting

    @Test
    fun `a toast - is current as soon as it is set, and not cleared yet`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Account created")

        show(harness, toast)

        assertThat(harness.presenter.current).isEqualTo(toast)
        assertThat(harness.cleared).isEmpty()
    }

    @Test
    fun `a toast - rests 4 seconds once it is in, then clears itself`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Account created")
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 3999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
        assertThat(harness.presenter.current).isNull()
    }

    @Test
    fun `a toast that wraps - rests a second more`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Account created. You can now log in with your email or phone number.")
        harness.presenter.measured(wraps = true, id = toast.id)
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 4999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a toast - is measured after it started - still rests by what was measured, once it is in`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Account created. You can now log in with your email or phone number.")
        show(harness, toast)

        // The layout reports during the fade-in, before the toast starts to rest.
        pass(100.milliseconds)
        harness.presenter.measured(wraps = true, id = toast.id)
        pass(ToastBehavior.appearDuration - 100.milliseconds + 4999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a measurement of another toast - does not make this one rest longer`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        harness.presenter.measured(wraps = true, id = -1L)
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 4.seconds)

        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a toast - while a screen reader is running - rests 6 seconds, so it can be heard`() = runTest {
        val harness = Harness(backgroundScope)
        harness.presenter.screenReaderChanged(true)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 5999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a toast - the screen reader was turned off again - rests the usual 4 seconds`() = runTest {
        val harness = Harness(backgroundScope)
        harness.presenter.screenReaderChanged(true)
        harness.presenter.screenReaderChanged(false)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 4.seconds)

        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a toast - the system asks for a longer time to act - rests that long`() = runTest {
        val harness = Harness(backgroundScope, adjustHold = { maxOf(it, 10.seconds) })
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 9999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a toast with a time of its own - rests that time, whatever its length`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Copied", duration = 2.seconds)
        harness.presenter.measured(wraps = true, id = toast.id)
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 1999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a toast with a time of zero - goes as soon as it is in`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Copied", duration = Duration.ZERO)
        show(harness, toast)

        pass(ToastBehavior.appearDuration)

        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a toast that was asked to stay forever - goes after a minute`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Copied", duration = Duration.INFINITE)
        show(harness, toast)

        pass(ToastBehavior.appearDuration + 59.seconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.seconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    // endregion

    // region replacing and leaving

    @Test
    fun `a new toast - replaces the current one, and has the whole time of its own`() = runTest {
        val harness = Harness(backgroundScope)
        val first = Auth0ToastMessage("Email verified")
        val second = Auth0ToastMessage("Phone number verified")
        show(harness, first)
        pass(ToastBehavior.appearDuration + 3.seconds)

        show(harness, second)
        assertThat(harness.presenter.current).isEqualTo(second)

        // The first one's timer would have ended here, and mustn't clear the second.
        pass(ToastBehavior.appearDuration + 3999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(second.id)
    }

    @Test
    fun `the same toast set again - changes nothing, and does not start its time over`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)
        pass(ToastBehavior.appearDuration + 3.seconds)

        show(harness, toast)
        pass(1.seconds)

        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `the app clears the toast - it stops, and the app is not told, since it did it`() = runTest {
        val harness = Harness(backgroundScope)
        show(harness, Auth0ToastMessage("Email verified"))
        pass(1.seconds)

        show(harness, null)
        pass(10.seconds)

        assertThat(harness.presenter.current).isNull()
        assertThat(harness.cleared).isEmpty()
    }

    @Test
    fun `dismissed - the toast goes at once, and its timer is left to nobody`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)
        pass(1.seconds)

        harness.presenter.dismiss(toast.id)
        pass(10.seconds)

        assertThat(harness.cleared).containsExactly(toast.id)
        assertThat(harness.presenter.current).isNull()
    }

    @Test
    fun `dismissed - a toast that was already replaced - is ignored`() = runTest {
        val harness = Harness(backgroundScope)
        val first = Auth0ToastMessage("Email verified")
        val second = Auth0ToastMessage("Phone number verified")
        show(harness, first)
        show(harness, second)

        harness.presenter.dismiss(first.id)

        assertThat(harness.presenter.current).isEqualTo(second)
        assertThat(harness.cleared).isEmpty()
    }

    @Test
    fun `the app sets the next toast as the last one is cleared - the next one runs its own time`() = runTest {
        val harness = Harness(backgroundScope)
        val next = Auth0ToastMessage("Phone number verified")
        val first = Auth0ToastMessage("Email verified")
        harness.onCleared = { id -> if (id == first.id) harness.presenter.sync(next) }
        show(harness, first)

        pass(ToastBehavior.appearDuration + 4.seconds)
        assertThat(harness.presenter.current).isEqualTo(next)
        assertThat(harness.cleared).containsExactly(first.id)

        pass(ToastBehavior.appearDuration + 4.seconds)
        assertThat(harness.cleared).containsExactly(first.id, next.id).inOrder()
    }

    // endregion

    // region swiping

    @Test
    fun `a drag - holds the toast while a finger is on it, however long`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)
        pass(ToastBehavior.appearDuration + 1.seconds)

        harness.presenter.dragChanged(active = true, id = toast.id)
        pass(30.seconds)

        assertThat(harness.cleared).isEmpty()
        assertThat(harness.presenter.current).isEqualTo(toast)
    }

    @Test
    fun `a drag that ends short - starts the whole time again`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)
        pass(ToastBehavior.appearDuration + 1.seconds)
        harness.presenter.dragChanged(active = true, id = toast.id)
        pass(10.seconds)

        harness.presenter.dragEnded(toast.id, translation = (-10).dp, edge = Auth0ToastEdge.Top)
        harness.presenter.dragChanged(active = false, id = toast.id)
        pass(3999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a drag that stops with no swipe, as when the system cancels it - lets the toast rest again`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)
        pass(ToastBehavior.appearDuration)
        harness.presenter.dragChanged(active = true, id = toast.id)

        harness.presenter.dragChanged(active = false, id = toast.id)
        pass(4.seconds)

        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a drag that started before the toast was in - waits for it to be in before the time starts`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)
        pass(100.milliseconds)

        harness.presenter.dragChanged(active = true, id = toast.id)
        harness.presenter.dragChanged(active = false, id = toast.id)
        pass(ToastBehavior.appearDuration - 100.milliseconds + 3999.milliseconds)
        assertThat(harness.cleared).isEmpty()

        pass(1.milliseconds)
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a swipe past the distance toward the edge - dismisses the toast`() = runTest {
        val top = Harness(backgroundScope)
        val above = Auth0ToastMessage("Email verified")
        show(top, above)
        top.presenter.dragEnded(above.id, translation = (-24).dp, edge = Auth0ToastEdge.Top)
        assertThat(top.cleared).containsExactly(above.id)

        val bottom = Harness(backgroundScope)
        val below = Auth0ToastMessage("Copied", edge = Auth0ToastEdge.Bottom)
        show(bottom, below)
        bottom.presenter.dragEnded(below.id, translation = 24.dp, edge = Auth0ToastEdge.Bottom)
        assertThat(bottom.cleared).containsExactly(below.id)
    }

    @Test
    fun `a swipe short of the distance, or away from the edge - leaves the toast`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Email verified")
        show(harness, toast)

        harness.presenter.dragEnded(toast.id, translation = (-23).dp, edge = Auth0ToastEdge.Top)
        harness.presenter.dragEnded(toast.id, translation = 80.dp, edge = Auth0ToastEdge.Top)

        assertThat(harness.cleared).isEmpty()
        assertThat(harness.presenter.current).isEqualTo(toast)
    }

    @Test
    fun `a swipe on a toast that was replaced - does not dismiss the new one`() = runTest {
        val harness = Harness(backgroundScope)
        val first = Auth0ToastMessage("Email verified")
        val second = Auth0ToastMessage("Phone number verified")
        show(harness, first)
        show(harness, second)

        harness.presenter.dragChanged(active = true, id = first.id)
        harness.presenter.dragEnded(first.id, translation = (-80).dp, edge = Auth0ToastEdge.Top)

        assertThat(harness.presenter.current).isEqualTo(second)
        assertThat(harness.cleared).isEmpty()
    }

    @Test
    fun `a drag on a toast that was replaced - does not hold the new one`() = runTest {
        val harness = Harness(backgroundScope)
        val first = Auth0ToastMessage("Email verified")
        val second = Auth0ToastMessage("Phone number verified")
        show(harness, first)
        show(harness, second)

        harness.presenter.dragChanged(active = true, id = first.id)
        pass(ToastBehavior.appearDuration + 4.seconds)

        assertThat(harness.cleared).containsExactly(second.id)
    }

    @Test
    fun `a toast cleared by the app under a finger - leaves nothing holding the next one`() = runTest {
        val harness = Harness(backgroundScope)
        val first = Auth0ToastMessage("Email verified")
        val next = Auth0ToastMessage("Phone number verified")
        show(harness, first)
        harness.presenter.dragChanged(active = true, id = first.id)

        show(harness, null)
        show(harness, next)
        pass(ToastBehavior.appearDuration + 4.seconds)

        assertThat(harness.cleared).containsExactly(next.id)
    }

    // endregion

    // region the screen

    @Test
    fun `the screen goes - the toast goes with it, and the app is told`() = runTest {
        val harness = Harness(backgroundScope)
        val toast = Auth0ToastMessage("Account created")
        show(harness, toast)
        pass(1.seconds)

        harness.presenter.hostDisappeared()
        pass(10.seconds)

        assertThat(harness.presenter.current).isNull()
        assertThat(harness.cleared).containsExactly(toast.id)
    }

    @Test
    fun `a screen with no toast - goes without telling the app anything`() = runTest {
        val harness = Harness(backgroundScope)

        harness.presenter.hostDisappeared()

        assertThat(harness.cleared).isEmpty()
    }

    // endregion
}
