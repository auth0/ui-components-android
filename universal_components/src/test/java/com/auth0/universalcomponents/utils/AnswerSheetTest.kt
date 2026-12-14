package com.auth0.universalcomponents.utils

import android.app.Activity
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

/** A system sheet's caller is always answered, so what waits for the sheet is never left waiting. */
class AnswerSheetTest {

    private val activity = mockk<Activity>()
    private val answers = mutableListOf<String>()

    @Test
    fun `a sheet that ends - is answered with how it ended`() = runTest {
        answerSheet(activity, "no activity", { "cancelled" }, answers::add) { "ended" }

        assertThat(answers).containsExactly("ended")
    }

    @Test
    fun `no Activity - is answered with no sheet shown`() = runTest {
        var shown = false

        answerSheet(null, "no activity", { "cancelled" }, answers::add) {
            shown = true
            "ended"
        }

        assertThat(answers).containsExactly("no activity")
        assertThat(shown).isFalse()
    }

    @Test
    fun `the screen goes away with the sheet open - is answered, and the cancellation goes on`() = runTest {
        val sheet = launch {
            answerSheet(activity, "no activity", { "cancelled" }, answers::add) { awaitCancellation() }
        }
        advanceUntilIdle()

        sheet.cancel()
        advanceUntilIdle()

        assertThat(answers).containsExactly("cancelled")
        assertThat(sheet.isCancelled).isTrue()
    }

    @Test
    fun `started at once in a screen that is already gone - is still answered`() = runTest {
        val gone = Job().apply { cancel() }

        launch(gone, start = CoroutineStart.UNDISPATCHED) {
            answerSheet(activity, "no activity", { "cancelled" }, answers::add) { awaitCancellation() }
        }

        assertThat(answers).containsExactly("cancelled")
    }

    @Test
    fun `started the usual way in a screen that is already gone - never runs, so is never answered`() = runTest {
        val gone = Job().apply { cancel() }

        launch(gone) {
            answerSheet(activity, "no activity", { "cancelled" }, answers::add) { awaitCancellation() }
        }
        advanceUntilIdle()

        // Why the sheet is launched with `CoroutineStart.UNDISPATCHED`.
        assertThat(answers).isEmpty()
    }

    @Test
    fun `the cancellation handed to the answer - is the one that stopped the sheet`() = runTest {
        var seen: CancellationException? = null
        val sheet = launch {
            val whenCancelled = { cancelled: CancellationException ->
                seen = cancelled
                "cancelled"
            }
            answerSheet(activity, "no activity", whenCancelled, answers::add) { awaitCancellation() }
        }
        advanceUntilIdle()

        sheet.cancel(CancellationException("screen gone"))
        advanceUntilIdle()

        assertThat(seen?.message).isEqualTo("screen gone")
    }
}
