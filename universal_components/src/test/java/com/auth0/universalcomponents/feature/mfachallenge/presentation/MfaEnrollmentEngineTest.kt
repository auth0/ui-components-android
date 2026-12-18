package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.CodeStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentRefusal
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentSent
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The engine runs a set-up's commands through the same one-request-at-a-time lane as a challenge's. */
@OptIn(ExperimentalCoroutinesApi::class)
class MfaEnrollmentEngineTest {

    private lateinit var repository: MfaRepository
    private val effects = mutableListOf<MfaEffect>()

    @Before
    fun setup() {
        repository = mockk()
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `a number - is sent once, and the code step opens on the number the server hides`() = runTest {
        coEvery { repository.enrollPhone(NUMBER) } returns Result.Success(EnrollmentSent.Sent(MASKED))
        val engine = onTheNumber()

        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        runCurrent()

        coVerify(exactly = 1) { repository.enrollPhone(NUMBER) }
        val code = engine.state.value as MfaState.CodeEntry
        assertThat(code.factor).isEqualTo(MfaFactor.EnrolledPhone(NUMBER, COUNTRY, MASKED))
    }

    @Test
    fun `a number the server refuses - stays on the number, with the reason`() = runTest {
        coEvery { repository.enrollPhone(NUMBER) } returns
            Result.Success(EnrollmentSent.Refused(EnrollmentRefusal.InvalidPhone))
        val engine = onTheNumber()

        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        runCurrent()

        assertThat(engine.state.value).isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY, error = NumberError.Invalid))
        assertThat(effects).isEmpty()
    }

    @Test
    fun `a second Continue while the first is on its way - sends nothing more`() = runTest {
        val answer = CompletableDeferred<Result<EnrollmentSent, MfaError>>()
        coEvery { repository.enrollPhone(NUMBER) } coAnswers { answer.await() }
        val engine = onTheNumber()

        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        runCurrent()
        answer.complete(Result.Success(EnrollmentSent.Sent(MASKED)))
        runCurrent()

        coVerify(exactly = 1) { repository.enrollPhone(NUMBER) }
    }

    @Test
    fun `a lost connection - keeps the number for another try, and the set-up goes on`() = runTest {
        coEvery { repository.enrollPhone(NUMBER) } returns Result.Error(MfaError.Network())
        val engine = onTheNumber()

        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        runCurrent()

        val number = engine.state.value as MfaState.EnrollNumber
        assertThat(number.requestError).isInstanceOf(MfaError.Network::class.java)
        assertThat(engine.isRunning).isTrue()
    }

    @Test
    fun `too many second factors - ends the set-up on its error screen`() = runTest {
        coEvery { repository.enrollPhone(NUMBER) } returns Result.Error(MfaError.TooManyAuthenticators())
        val engine = onTheNumber()

        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        runCurrent()

        assertThat(engine.state.value).isInstanceOf(MfaState.Failed::class.java)
        assertThat(effects.single()).isInstanceOf(MfaEffect.Failed::class.java)
        assertThat(engine.isRunning).isFalse()
    }

    @Test
    fun `the right code - signs in`() = runTest {
        val credentials = mockk<Credentials>()
        coEvery { repository.enrollPhone(NUMBER) } returns Result.Success(EnrollmentSent.Sent(MASKED))
        coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.Verified(credentials))
        val engine = onTheNumber()
        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        runCurrent()

        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `a typo - Edit from the code, a corrected number, a second send - shows the new number's mask, each sent once`() =
        runTest {
            val corrected = "+14155550199"
            val correctedMask = "+1415*****99"
            coEvery { repository.enrollPhone(NUMBER) } returns Result.Success(EnrollmentSent.Sent(MASKED))
            coEvery { repository.enrollPhone(corrected) } returns Result.Success(EnrollmentSent.Sent(correctedMask))
            val engine = onTheNumber()
            engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
            runCurrent()
            assertThat((engine.state.value as MfaState.CodeEntry).factor).isEqualTo(PHONE)

            engine.onIntent(MfaIntent.Edit)
            runCurrent()
            assertThat(engine.state.value).isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY))
            engine.onIntent(MfaIntent.SubmitNumber(corrected, COUNTRY))
            runCurrent()

            val code = engine.state.value as MfaState.CodeEntry
            assertThat(code.factor).isEqualTo(MfaFactor.EnrolledPhone(corrected, COUNTRY, correctedMask))
            coVerify(exactly = 1) { repository.enrollPhone(NUMBER) }
            coVerify(exactly = 1) { repository.enrollPhone(corrected) }
            assertThat(effects).isEmpty()
        }

    /** MFA started with a phone to set up, and the phone chosen on the list. */
    private fun TestScope.onTheNumber(): MfaEngine {
        val engine = MfaEngine(
            reducer = MfaReducer(emptyList(), listOf(EnrollmentOption.Phone)),
            repository = repository,
            hostScope = backgroundScope,
            onEffect = { effects += it },
        )
        engine.start()
        engine.onIntent(MfaIntent.SelectEnrollment(EnrollmentOption.Phone))
        runCurrent()
        return engine
    }

    private companion object {
        const val NUMBER = "+14155550123"
        const val COUNTRY = "United States"
        const val MASKED = "+1415*****23"
        val PHONE = MfaFactor.EnrolledPhone(NUMBER, COUNTRY, MASKED)
    }
}
