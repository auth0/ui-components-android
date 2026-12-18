package com.auth0.universalcomponents.presentation.ui.components.sheet

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class Auth0BottomSheetCloseStateTest {

    private val events = mutableListOf<String>()
    private val state = Auth0BottomSheetCloseState(onDismissed = { events += "dismissed" })

    @Test
    fun `finish - tells the host first, then runs the action that closed the sheet`() {
        state.begin { events += "action" }
        state.finish()

        assertThat(events).containsExactly("dismissed", "action").inOrder()
    }

    @Test
    fun `finish - closed by Back or the scrim after an option was tapped - the action still runs once`() {
        state.begin { events += "action" }
        // The Material sheet's own hide cancelled ours and reports the close first.
        state.finish()
        state.finish()

        assertThat(events).containsExactly("dismissed", "action").inOrder()
    }

    @Test
    fun `finish - closed by Back with no option tapped - tells the host once`() {
        state.finish()
        state.finish()

        assertThat(events).containsExactly("dismissed")
    }

    @Test
    fun `begin - a second tap while closing - is ignored`() {
        assertThat(state.begin { events += "first" }).isTrue()
        assertThat(state.begin { events += "second" }).isFalse()
        state.finish()

        assertThat(events).containsExactly("dismissed", "first").inOrder()
    }

    @Test
    fun `begin - after the sheet closed - is ignored`() {
        state.finish()

        assertThat(state.begin { events += "late" }).isFalse()
        assertThat(events).containsExactly("dismissed")
    }

    @Test
    fun `cancel - the sheet sprang back open - the next tap can close it, and the old action never runs`() {
        state.begin { events += "old" }
        state.cancel()

        assertThat(state.isClosing).isFalse()
        assertThat(state.begin { events += "new" }).isTrue()
        state.finish()

        assertThat(events).containsExactly("dismissed", "new").inOrder()
    }

    @Test
    fun `cancel - a swipe closes the sheet afterwards - the dropped action does not fire`() {
        state.begin { events += "old" }
        state.cancel()
        state.finish()

        assertThat(events).containsExactly("dismissed")
    }

    @Test
    fun `cancel - after the sheet closed - does nothing`() {
        state.begin { events += "action" }
        state.finish()
        state.cancel()

        assertThat(state.begin { events += "late" }).isFalse()
    }

    @Test
    fun `isClosing - is true from begin until finish`() {
        assertThat(state.isClosing).isFalse()
        state.begin {}
        assertThat(state.isClosing).isTrue()
    }

    @Test
    fun `isClosing - stays true once the sheet is hidden, so a hidden sheet never takes a tap again`() {
        state.begin {}
        state.finish()

        assertThat(state.isClosing).isTrue()
    }
}
