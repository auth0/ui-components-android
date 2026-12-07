package com.auth0.universalcomponents.presentation.ui.utils

import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.auth0.universalcomponents.utils.findActivity

/**
 * Keeps the Activity's window out of screenshots, screen recordings and the recent-apps preview while it is on screen,
 * for a screen that shows a live secret: a new recovery code, or a password shown as text. The window is the
 * Activity's, so what the app draws over the login (a screen it replaced, or a headless app's own) is covered too; a
 * Dialog or bottom sheet that holds the login has a window of its own and is not. A window the app already secured
 * stays secured when this leaves.
 */
@Composable
internal fun SecureWindow() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        // Only a window this call secured is cleared on the way out.
        val window = activity?.window?.takeIf { it.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0 }
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
