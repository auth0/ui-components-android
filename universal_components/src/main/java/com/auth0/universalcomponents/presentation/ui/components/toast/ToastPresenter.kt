package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * Runs one toast at a time: when it is in, how long it rests, and when it goes. It holds the state the host can't test,
 * and the host only draws and forwards what happens on screen. [scope] is where the timers run; a test hands over one
 * whose clock it moves itself.
 *
 * Every call that names a toast carries its `id`, and is ignored when that toast is no longer the current one, so a
 * late timer, drag or measurement can't touch the toast that replaced it.
 *
 * [onFinished] is told the id of a toast that went, so the app can clear its state if it still holds it. [adjustHold]
 * is the last word on how long a toast rests: the host lengthens it to what the user asked the system for.
 *
 * Must be used from one thread, the main one: [scope] runs there, and so must every call.
 */
internal class ToastPresenter(
    private val scope: CoroutineScope,
    private val onFinished: (Long) -> Unit,
    private val adjustHold: (Duration) -> Duration = { it },
) {

    var current: Auth0ToastMessage? = null
        private set

    private var isDragging = false
    private var hasAppeared = false

    /**
     * What the layout reported, and for which toast. The layout can report before the presenter has started the toast,
     * so it is kept by id and read only for that toast, never reset.
     */
    private var measurement: Pair<Long, Boolean>? = null
    private var screenReaderRunning = false
    private var appearJob: Job? = null
    private var restJob: Job? = null

    // region The app

    /** What the app's state holds now. A new message replaces the current one. */
    fun sync(message: Auth0ToastMessage?) {
        if (message == null) {
            stop()
            current = null
            return
        }
        if (message.id == current?.id) return
        start(message)
    }

    // endregion

    // region The host

    /**
     * The screen is gone, so the toast goes with it. Without this it would show again when the screen came back, long
     * after what it said.
     */
    fun hostDisappeared() {
        val id = current?.id
        stop()
        current = null
        if (id != null) onFinished(id)
    }

    // endregion

    // region The toast

    fun dismiss(id: Long) = finish(id)

    /** The message was laid out: whether it needs a second line. Used when the hold is decided, for this toast only. */
    fun measured(wraps: Boolean, id: Long) {
        measurement = id to wraps
    }

    fun screenReaderChanged(isRunning: Boolean) {
        screenReaderRunning = isRunning
    }

    /** A drag started or stopped (it also stops when the system cancels it). The toast doesn't leave under a finger. */
    fun dragChanged(active: Boolean, id: Long) {
        if (current?.id != id) return
        if (active) {
            isDragging = true
            restJob?.cancel()
            restJob = null
        } else if (isDragging) {
            isDragging = false
            startRest()
        }
    }

    /**
     * A drag ended past the distance, toward the toast's edge: the toast goes. Short of it, [dragChanged] restarts the
     * hold.
     */
    fun dragEnded(id: Long, translation: Dp, edge: Auth0ToastEdge = Auth0ToastEdge.Top) {
        if (current?.id != id || !ToastBehavior.shouldDismiss(translation, edge)) return
        finish(id)
    }

    // endregion

    // region Timing

    private fun start(message: Auth0ToastMessage) {
        stop()
        current = message
        hasAppeared = false
        isDragging = false
        appearJob = scope.launch { appear(message) }
    }

    /** After the fade-in, and so after the toast was laid out: let it rest. */
    private suspend fun appear(message: Auth0ToastMessage) {
        delay(ToastBehavior.appearDuration)
        if (current?.id != message.id) return
        hasAppeared = true
        startRest()
    }

    private fun startRest() {
        val message = current ?: return
        if (!hasAppeared || isDragging) return
        restJob?.cancel()
        restJob = scope.launch { rest(message) }
    }

    private suspend fun rest(message: Auth0ToastMessage) {
        val wraps = measurement?.let { (id, wraps) -> id == message.id && wraps } == true
        val hold = adjustHold(ToastBehavior.hold(wraps, screenReaderRunning, message.duration))
        delay(hold)
        // A timer that ended just as it was replaced mustn't clear the toast that replaced it.
        if (current?.id != message.id || isDragging) return
        finish(message.id)
    }

    private fun finish(id: Long) {
        if (current?.id != id) return
        stop()
        current = null
        onFinished(id)
    }

    private fun stop() {
        appearJob?.cancel()
        restJob?.cancel()
        appearJob = null
        restJob = null
    }

    // endregion
}
