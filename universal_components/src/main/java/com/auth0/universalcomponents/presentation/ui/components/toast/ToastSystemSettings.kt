package com.auth0.universalcomponents.presentation.ui.components.toast

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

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

/**
 * Lengthens a rest to what the user asked the system for ("Time to take action", and what Switch Access or Voice Access
 * set), which the screen reader check alone misses. Never shortens it.
 */
@Composable
internal fun rememberRecommendedHold(): (Duration) -> Duration {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    val flags = AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_TEXT
    return remember(manager) {
        val recommended: (Duration) -> Duration = { hold ->
            manager?.getRecommendedTimeoutMillis(hold.inWholeMilliseconds.toInt(), flags)?.milliseconds ?: hold
        }
        recommended
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
