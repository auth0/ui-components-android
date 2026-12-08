package com.auth0.universalcomponents.presentation.ui.utils

import android.view.Window
import android.view.WindowManager.LayoutParams
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class SecureWindowHoldsTest {

    @Test
    fun `one - secures the window while on screen`() {
        val window = fakeWindow()

        SecureWindowHolds.hold(window)
        assertThat(window.isSecure).isTrue()

        SecureWindowHolds.release(window)
        assertThat(window.isSecure).isFalse()
    }

    @Test
    fun `two at once - the window stays secured until the last one leaves`() {
        val window = fakeWindow()

        SecureWindowHolds.hold(window)
        SecureWindowHolds.hold(window)
        SecureWindowHolds.release(window)
        assertThat(window.isSecure).isTrue()

        SecureWindowHolds.release(window)
        assertThat(window.isSecure).isFalse()
    }

    @Test
    fun `a window the app secured - stays secured`() {
        val window = fakeWindow(secured = true)

        SecureWindowHolds.hold(window)
        SecureWindowHolds.hold(window)
        SecureWindowHolds.release(window)
        SecureWindowHolds.release(window)

        assertThat(window.isSecure).isTrue()
    }

    @Test
    fun `secured again after the last one left - is cleared again`() {
        val window = fakeWindow()

        SecureWindowHolds.hold(window)
        SecureWindowHolds.release(window)
        SecureWindowHolds.hold(window)
        assertThat(window.isSecure).isTrue()

        SecureWindowHolds.release(window)
        assertThat(window.isSecure).isFalse()
    }

    @Test
    fun `a release with nothing held - changes nothing`() {
        val window = fakeWindow(secured = true)

        SecureWindowHolds.release(window)

        assertThat(window.isSecure).isTrue()
    }

    private val Window.isSecure: Boolean get() = attributes.flags and FLAG_SECURE != 0

    private fun fakeWindow(secured: Boolean = false): Window {
        val params = LayoutParams().apply { flags = if (secured) FLAG_SECURE else 0 }
        return mockk {
            every { attributes } returns params
            every { addFlags(any()) } answers { params.flags = params.flags or firstArg<Int>() }
            every { clearFlags(any()) } answers { params.flags = params.flags and firstArg<Int>().inv() }
        }
    }
}
