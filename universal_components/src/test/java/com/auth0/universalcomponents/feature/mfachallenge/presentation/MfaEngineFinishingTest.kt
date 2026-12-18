package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.PushStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * A sign-in that arrives while a set-up sheet is on screen waits for the sheet to slide away, then goes on, once. The
 * engine is driven by an approved push here, as the sign-in itself is not what is being checked.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MfaEngineFinishingTest {

    private val credentials = mockk<Credentials>()
    private val effects = mutableListOf<MfaEffect>()
    private val repository = mockk<MfaRepository> {
        coEvery { sendPush(any()) } returns Result.Success(PushStatus.Pending(POLL, canResend = true))
        coEvery { checkPushStatus() } returns Result.Success(PushStatus.Approved(credentials))
    }

    @Test
    fun `no sheet - the sign-in goes on at once`() = runTest {
        started()

        waitFor(POLL)

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `a sheet on screen - the sign-in waits until it has closed`() = runTest {
        val engine = started()
        engine.onSheetShown(true)

        waitFor(POLL)
        assertThat(effects).isEmpty()
        assertThat(engine.isFinishing.value).isTrue()

        engine.onSheetClosed()
        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `the sheet closes and the timeout comes too - the sign-in goes on once`() = runTest {
        val engine = started()
        engine.onSheetShown(true)
        waitFor(POLL)

        engine.onSheetClosed()
        waitFor(TIMEOUT * 2)
        engine.onSheetClosed()

        assertThat(effects).hasSize(1)
    }

    @Test
    fun `the screen never says the sheet closed - the sign-in goes on after the timeout`() = runTest {
        val engine = started()
        engine.onSheetShown(true)
        waitFor(POLL)

        waitFor(TIMEOUT - 1)
        assertThat(effects).isEmpty()
        waitFor(1)

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `the sheet goes away while the sign-in is held, a rotation say - it goes on there and then`() = runTest {
        val engine = started()
        engine.onSheetShown(true)
        waitFor(POLL)

        engine.onSheetShown(false)

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `while the sign-in is held - taps are ignored`() = runTest {
        val engine = started()
        engine.onSheetShown(true)
        waitFor(POLL)
        val before = engine.state.value

        engine.onIntent(MfaIntent.Back)
        engine.back()

        assertThat(engine.state.value).isEqualTo(before)
        assertThat(effects).isEmpty()
    }

    private fun TestScope.started(): MfaEngine {
        val engine = MfaEngine(
            reducer = MfaReducer(listOf(PHONE)),
            repository = repository,
            hostScope = backgroundScope,
            onEffect = { effects += it },
        )
        engine.start()
        runCurrent()
        return engine
    }

    private fun TestScope.waitFor(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private companion object {
        val PHONE = MfaFactor.Push(0, "Jane's phone")
        const val POLL = 3_000L
        const val TIMEOUT = 1_000L
    }
}
