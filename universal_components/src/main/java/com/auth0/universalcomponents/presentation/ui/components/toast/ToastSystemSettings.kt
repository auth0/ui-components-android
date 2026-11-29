package com.auth0.universalcomponents.presentation.ui.components.toast

import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Whether a screen reader that explores by touch (TalkBack) is running. A toast rests longer while one is, so what it
 * says can be heard.
 */
@Composable
internal fun rememberScreenReaderRunning(): State<Boolean> {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    val running = remember { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { running.value = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        // It may have changed between the first composition and now.
        running.value = manager?.isTouchExplorationEnabled == true
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return running
}
