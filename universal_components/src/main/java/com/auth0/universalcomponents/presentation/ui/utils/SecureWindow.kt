package com.auth0.universalcomponents.presentation.ui.utils

import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.auth0.universalcomponents.utils.findActivity
import java.util.WeakHashMap

/**
 * Keeps the Activity's window out of screenshots, screen recordings and the recent-apps preview while it is on screen,
 * for a screen that shows a live secret: a new recovery code, or a password shown as text. The window is the
 * Activity's, so what the app draws over the login (a screen it replaced, or a headless app's own) is covered too; a
 * Dialog or bottom sheet that holds the login has a window of its own and is not. Several can be on screen at once:
 * the window stays secured until the last one leaves, and a window the app already secured stays secured.
 */
@Composable
internal fun SecureWindow() {
    val window = LocalContext.current.findActivity()?.window
    DisposableEffect(window) {
        window?.let(SecureWindowHolds::hold)
        onDispose { window?.let(SecureWindowHolds::release) }
    }
}

/** How many [SecureWindow]s each window has on screen. Main thread only, as composition is. */
internal object SecureWindowHolds {

    private class Holds(val securedByApp: Boolean) {
        var count = 0
    }

    private val holds = WeakHashMap<Window, Holds>()

    fun hold(window: Window) {
        val entry = holds.getOrPut(window) {
            Holds(securedByApp = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        if (entry.count++ == 0 && !entry.securedByApp) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun release(window: Window) {
        val entry = holds[window] ?: return
        if (--entry.count > 0) return
        holds.remove(window)
        if (!entry.securedByApp) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
