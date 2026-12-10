package com.auth0.universalcomponents.utils

import android.app.Activity
import kotlin.coroutines.cancellation.CancellationException

/**
 * Shows a system sheet with [activity] through [show] and hands [answer] how it ended, always: what waits for the
 * sheet is never left waiting for an answer that can't come. With no Activity the sheet can't be shown, and
 * [withoutActivity] is the answer. When the screen goes away with the sheet open (a rotation, say) the request is
 * cancelled, [whenCancelled] is answered before the cancellation goes on, and whatever was waiting ignores it if it
 * isn't waiting any more.
 *
 * Run it where a cancelled screen still reaches the `try`, for example `launch(start = CoroutineStart.UNDISPATCHED)`:
 * a coroutine cancelled before it starts never runs, and so never answers.
 */
internal suspend fun <T> answerSheet(
    activity: Activity?,
    withoutActivity: T,
    whenCancelled: (CancellationException) -> T,
    answer: (T) -> Unit,
    show: suspend (Activity) -> T,
) {
    val ended = try {
        activity?.let { show(it) } ?: withoutActivity
    } catch (cancelled: CancellationException) {
        answer(whenCancelled(cancelled))
        throw cancelled
    }
    answer(ended)
}
