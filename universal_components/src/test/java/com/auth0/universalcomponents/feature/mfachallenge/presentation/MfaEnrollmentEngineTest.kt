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
import kotlinx.coroutines.test.advanceTimeBy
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

    @Test
    fun `the code, with a recovery code next - keeps verifying, asks for the code once, and shows it to save`() = runTest {
        val answer = CompletableDeferred<Result<String, MfaError>>()
        coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
        coEvery { repository.enrollRecoveryCode() } coAnswers { answer.await() }
        val engine = onTheCode()

        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()

        // No screen comes between: Continue keeps spinning while the code is fetched, and Back does nothing.
        assertThat((engine.state.value as MfaState.CodeEntry).phase).isEqualTo(CodePhase.Verifying)
        engine.onIntent(MfaIntent.Back)
        answer.complete(Result.Success(NEW_CODE))
        runCurrent()

        coVerify(exactly = 1) { repository.enrollRecoveryCode() }
        val save = engine.state.value as MfaState.SaveRecoveryCode
        assertThat(save.newCode).isEqualTo(NEW_CODE)
        assertThat(save.isSetUp).isTrue()
        assertThat(effects).isEmpty()
    }

    @Test
    fun `the saved recovery code - signs in once the server is told`() = runTest {
        val credentials = mockk<Credentials>()
        coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
        coEvery { repository.enrollRecoveryCode() } returns Result.Success(NEW_CODE)
        coEvery { repository.confirmRecoveryCode() } returns Result.Success(CodeStatus.Verified(credentials))
        val engine = onTheCode()
        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()

        engine.onIntent(MfaIntent.Back)
        assertThat(engine.state.value).isInstanceOf(MfaState.SaveRecoveryCode::class.java)
        assertThat(effects).isEmpty()

        engine.onIntent(MfaIntent.ConfirmRecoveryCode)
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `a lost connection while telling the server - keeps the code on show, to tell it again`() = runTest {
        val credentials = mockk<Credentials>()
        coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
        coEvery { repository.enrollRecoveryCode() } returns Result.Success(NEW_CODE)
        coEvery { repository.confirmRecoveryCode() } returnsMany listOf(
            Result.Error(MfaError.Network()),
            Result.Success(CodeStatus.Verified(credentials)),
        )
        val engine = onTheCode()
        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()

        engine.onIntent(MfaIntent.ConfirmRecoveryCode)
        runCurrent()
        val save = engine.state.value as MfaState.SaveRecoveryCode
        assertThat(save.newCode).isEqualTo(NEW_CODE)
        assertThat(save.requestError).isInstanceOf(MfaError.Network::class.java)

        engine.onIntent(MfaIntent.ConfirmRecoveryCode)
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `a lost connection asking for the recovery code - keeps the set-up, and Try again asks once more`() = runTest {
        val credentials = mockk<Credentials>()
        coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
        coEvery { repository.enrollRecoveryCode() } returnsMany listOf(
            Result.Error(MfaError.Network()),
            Result.Success(NEW_CODE),
        )
        coEvery { repository.confirmRecoveryCode() } returns Result.Success(CodeStatus.Verified(credentials))
        val engine = onTheCode()

        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()

        assertThat(engine.state.value).isInstanceOf(MfaState.RecoveryCodeMissing::class.java)
        assertThat(effects).isEmpty()
        assertThat(engine.isRunning).isTrue()

        engine.onIntent(MfaIntent.RetryRecoveryCode)
        runCurrent()

        coVerify(exactly = 2) { repository.enrollRecoveryCode() }
        assertThat((engine.state.value as MfaState.SaveRecoveryCode).newCode).isEqualTo(NEW_CODE)

        engine.onIntent(MfaIntent.ConfirmRecoveryCode)
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
        // The phone was checked once: asking for the code again never sends the typed code a second time.
        coVerify(exactly = 1) { repository.verifyCode(PHONE, "123456") }
    }

    @Test
    fun `Try again - while the ask is on its way - sends nothing more, and a second lost connection can be tried again`() =
        runTest {
            val second = CompletableDeferred<Result<String, MfaError>>()
            val lost: Result<String, MfaError> = Result.Error(MfaError.Network())
            var asks = 0
            coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
            coEvery { repository.enrollRecoveryCode() } coAnswers { if (++asks == 1) lost else second.await() }
            val engine = onTheCode()
            engine.onIntent(MfaIntent.SubmitCode("123456"))
            runCurrent()

            engine.onIntent(MfaIntent.RetryRecoveryCode)
            engine.onIntent(MfaIntent.RetryRecoveryCode)
            runCurrent()

            assertThat((engine.state.value as MfaState.RecoveryCodeMissing).isRetrying).isTrue()
            coVerify(exactly = 2) { repository.enrollRecoveryCode() }

            second.complete(Result.Error(MfaError.Network()))
            runCurrent()

            val missing = engine.state.value as MfaState.RecoveryCodeMissing
            assertThat(missing.isRetrying).isFalse()
            assertThat(effects).isEmpty()
        }

    @Test
    fun `a server that could not answer the ask for the recovery code - keeps the set-up, and Try again asks once more`() =
        runTest {
            coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
            coEvery { repository.enrollRecoveryCode() } returnsMany
                listOf(Result.Error(MfaError.Unexpected()), Result.Success(NEW_CODE))
            val engine = onTheCode()

            engine.onIntent(MfaIntent.SubmitCode("123456"))
            runCurrent()

            val missing = engine.state.value as MfaState.RecoveryCodeMissing
            assertThat(missing.cause).isEqualTo(MfaState.RecoveryCodeMissing.Cause.ServerFailed)
            assertThat(effects).isEmpty()
            assertThat(engine.isRunning).isTrue()

            engine.onIntent(MfaIntent.RetryRecoveryCode)
            runCurrent()

            assertThat((engine.state.value as MfaState.SaveRecoveryCode).newCode).isEqualTo(NEW_CODE)
            coVerify(exactly = 1) { repository.verifyCode(PHONE, "123456") }
        }

    @Test
    fun `a server that could not answer Continue in a set-up - keeps the code on show, and Continue again signs in`() = runTest {
        val credentials = mockk<Credentials>()
        val failed = MfaError.Unexpected()
        coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
        coEvery { repository.enrollRecoveryCode() } returns Result.Success(NEW_CODE)
        coEvery { repository.confirmRecoveryCode() } returnsMany
            listOf(Result.Error(failed), Result.Success(CodeStatus.Verified(credentials)))
        val engine = onTheCode()
        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()

        engine.onIntent(MfaIntent.ConfirmRecoveryCode)
        runCurrent()

        val save = engine.state.value as MfaState.SaveRecoveryCode
        assertThat(save.newCode).isEqualTo(NEW_CODE)
        assertThat(save.isConfirming).isFalse()
        assertThat(save.requestError).isSameInstanceAs(failed)
        assertThat(effects).isEmpty()
        assertThat(engine.isRunning).isTrue()

        engine.onIntent(MfaIntent.ConfirmRecoveryCode)
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
        coVerify(exactly = 2) { repository.confirmRecoveryCode() }
    }

    @Test
    fun `any other failure asking for the recovery code - ends the set-up, the first time or the second`() = runTest {
        listOf(MfaError.TokenInvalid(), MfaError.TooManyAttempts()).forEach { error ->
            effects.clear()
            coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
            coEvery { repository.enrollRecoveryCode() } returns Result.Error(error)
            val engine = onTheCode()

            engine.onIntent(MfaIntent.SubmitCode("123456"))
            runCurrent()

            assertThat(engine.state.value).isInstanceOf(MfaState.Failed::class.java)
            assertThat(effects.single()).isEqualTo(MfaEffect.Failed(error))
            assertThat(engine.isRunning).isFalse()
        }

        effects.clear()
        val refused = MfaError.TokenInvalid()
        coEvery { repository.enrollRecoveryCode() } returnsMany
            listOf(Result.Error(MfaError.Network()), Result.Error(refused))
        val engine = onTheCode()
        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()
        engine.onIntent(MfaIntent.RetryRecoveryCode)
        runCurrent()

        assertThat(effects.single()).isEqualTo(MfaEffect.Failed(refused))
        assertThat(engine.isRunning).isFalse()
    }

    @Test
    fun `close, then set up again, while a code goes out again slowly - is held back, so only the one text goes out`() =
        runTest {
            val slow = CompletableDeferred<Result<EnrollmentSent, MfaError>>()
            var sends = 0
            coEvery { repository.enrollPhone(NUMBER) } coAnswers {
                if (++sends == 1) Result.Success(EnrollmentSent.Sent(MASKED)) else slow.await()
            }
            val engine = onTheNumber()
            engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
            runCurrent()
            advanceTimeBy(MfaReducer.RESEND_COOLDOWN_SECONDS * 1_000L)
            // The last second's tick is due at the stroke, so it runs here, and only then is Resend open.
            runCurrent()
            engine.onIntent(MfaIntent.Resend)
            runCurrent()
            assertThat((engine.state.value as MfaState.CodeEntry).phase).isEqualTo(CodePhase.Resending)

            // The user closes the sheet and starts a number again while the second text is still on its way.
            engine.onIntent(MfaIntent.CloseSheet)
            engine.onIntent(MfaIntent.Back)
            engine.onIntent(MfaIntent.SelectEnrollment(EnrollmentOption.Phone))
            engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
            runCurrent()

            assertThat(engine.state.value).isInstanceOf(MfaState.CodeEntry::class.java)
            coVerify(exactly = 2) { repository.enrollPhone(NUMBER) }

            slow.complete(Result.Success(EnrollmentSent.Sent(MASKED)))
            runCurrent()

            assertThat((engine.state.value as MfaState.CodeEntry).phase).isEqualTo(CodePhase.Ready)
            coVerify(exactly = 2) { repository.enrollPhone(NUMBER) }
        }

    @Test
    fun `the new recovery code - is never written out by the state, the answer or the log line`() = runTest {
        coEvery { repository.verifyCode(PHONE, "123456") } returns Result.Success(CodeStatus.RecoveryCodeNext)
        coEvery { repository.enrollRecoveryCode() } returns Result.Success(NEW_CODE)
        val engine = onTheCode()
        engine.onIntent(MfaIntent.SubmitCode("123456"))
        runCurrent()

        val written = listOf(engine.state.value, MfaOutcome.RecoveryCodeFetched(NEW_CODE), MfaCommand.StartRecoveryCode)
        assertThat(written.joinToString { it.toString() }).doesNotContain(NEW_CODE)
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

    /** The number was sent, so the code step is on show. */
    private fun TestScope.onTheCode(): MfaEngine {
        coEvery { repository.enrollPhone(NUMBER) } returns Result.Success(EnrollmentSent.Sent(MASKED))
        val engine = onTheNumber()
        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, COUNTRY))
        runCurrent()
        return engine
    }

    private companion object {
        const val NUMBER = "+14155550123"
        const val COUNTRY = "United States"
        const val MASKED = "+1415*****23"
        const val NEW_CODE = "ABCD-EFGH-IJKL"
        val PHONE = MfaFactor.EnrolledPhone(NUMBER, COUNTRY, MASKED)
    }
}
