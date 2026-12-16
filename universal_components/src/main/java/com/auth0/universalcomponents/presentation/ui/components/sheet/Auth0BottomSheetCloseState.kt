package com.auth0.universalcomponents.presentation.ui.components.sheet

/**
 * Makes sure a closing sheet tells the host once, and runs the action that closed it once, however the sheet ends
 * up hidden: our own hide, or the Back, scrim and swipe hides of the Material sheet, which can cancel ours.
 *
 * If the host removes the sheet before the hide ends, the action is dropped with it.
 */
internal class Auth0BottomSheetCloseState(private val onDismissed: () -> Unit) {
    private var pending: (() -> Unit)? = null
    private var isFinished = false

    /** True from [begin] until the sheet is hidden or the close is [cancel]led. */
    var isClosing = false
        private set

    /** True when the caller should now hide the sheet; false when the sheet is already closing or closed. */
    fun begin(then: () -> Unit): Boolean {
        if (isClosing || isFinished) return false
        isClosing = true
        pending = then
        return true
    }

    /** The sheet is open again, so the close that began is over: a new tap may begin one, and the old action is dropped. */
    fun cancel() {
        if (isFinished) return
        isClosing = false
        pending = null
    }

    /** The sheet is hidden. Tells the host, then runs the action that began the close, if any. Later calls do nothing. */
    fun finish() {
        if (isFinished) return
        isFinished = true
        val then = pending
        pending = null
        onDismissed()
        then?.invoke()
    }
}
