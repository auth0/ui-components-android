package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.mfachallenge.AuthenticatorListHeader
import com.auth0.universalcomponents.feature.mfachallenge.EmailChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaFactorId
import com.auth0.universalcomponents.feature.mfachallenge.MfaStep
import com.auth0.universalcomponents.feature.mfachallenge.MfaStepStream
import com.auth0.universalcomponents.feature.mfachallenge.PhoneChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.PushChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.RecoveryCodeChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.TotpChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.CodeStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentSent
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.PushStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/** A headless app draws from the stream, so a run of the real engine is read there as steps. */
@OptIn(ExperimentalCoroutinesApi::class)
class MfaStepStreamMirrorTest {

    private lateinit var repository: MfaRepository
    private val stream = MfaStepStream()
    private val effects = mutableListOf<MfaEffect>()
    private var left = 0

    @Before
    fun setup() {
        repository = mockk()
        coEvery { repository.sendPush(any()) } returns Result.Success(PushStatus.Pending(POLL, canResend = true))
        coEvery { repository.checkPushStatus() } returns Result.Success(PushStatus.Pending(POLL, canResend = true))
    }

    @Test
    fun `no MFA yet - nothing to draw and no result`() {
        assertThat(stream.step.value).isNull()
        assertThat(stream.result.value).isNull()
    }

    @Test
    fun `list - the stream shows it, and a pick from it sends the push and moves on to the push step`() = runTest {
        val engine = started(PHONE, TABLET)
        assertThat(stream.step.value).isInstanceOf(MfaStep.AuthenticatorList::class.java)

        val list = stream.step.value as MfaStep.AuthenticatorList
        list.model.select("push:1")
        runCurrent()

        val model = (stream.step.value as MfaStep.Factor).step.model as PushChallengeModel
        assertThat(model.deviceName).isEqualTo("Jane's tablet")
        assertThat(model.resendAvailableIn).isEqualTo(RESEND_SECONDS)
        assertThat(engine.isRunning).isTrue()
    }

    @Test
    fun `push step - the countdown on its model moves every second`() = runTest {
        started(PHONE)
        val before = (stream.step.value as MfaStep.Factor).step.model as PushChallengeModel

        advanceTimeBy(3_000)
        runCurrent()

        val after = (stream.step.value as MfaStep.Factor).step.model as PushChallengeModel
        assertThat(after.resendAvailableIn).isEqualTo(before.resendAvailableIn - 3)
    }

    @Test
    fun `push step - Switch from the app's own button - returns to the list`() = runTest {
        started(PHONE, TABLET, select = PHONE)
        val model = (stream.step.value as MfaStep.Factor).step.model as PushChallengeModel

        model.switchFactor()
        runCurrent()

        val list = stream.step.value as MfaStep.AuthenticatorList
        assertThat(list.model.pendingRowId).isNull()
    }

    @Test
    fun `cancel - from the app's own button - ends MFA with a restart`() = runTest {
        val engine = started(PHONE)
        val model = (stream.step.value as MfaStep.Factor).step.model as PushChallengeModel

        model.cancel()
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Restart)
        assertThat(engine.isRunning).isFalse()
    }

    @Test
    fun `failure - the stream shows the error step, and its leave goes to the host`() = runTest {
        coEvery { repository.checkPushStatus() } returns Result.Error(MfaError.Rejected())
        started(PHONE)
        advanceTimeBy(POLL)
        runCurrent()

        val step = stream.step.value as MfaStep.Error
        step.model.leave()

        assertThat(step.model.error).isInstanceOf(MfaError.Rejected::class.java)
        assertThat(left).isEqualTo(1)
    }

    @Test
    fun `no usable factor - there is no step to draw, so the login can show its own screen`() = runTest {
        val engine = started()

        assertThat(stream.step.value).isNull()
        assertThat(engine.state.value.isNoEligibleFactors).isTrue()
        assertThat(effects).hasSize(1)
    }

    @Test
    fun `approved - the engine ends with the credentials`() = runTest {
        val credentials = mockk<Credentials>()
        coEvery { repository.checkPushStatus() } returns Result.Success(PushStatus.Approved(credentials))
        started(PHONE)

        advanceTimeBy(POLL)
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `phone code - the stream shows its model, and a code typed in the app's own screen signs in`() = runTest {
        val credentials = mockk<Credentials>()
        coEvery { repository.sendPhoneCode(SMS) } returns Result.Success(true)
        coEvery { repository.verifyCode(SMS, "123456") } returns Result.Success(CodeStatus.Verified(credentials))
        started(SMS)

        val step = (stream.step.value as MfaStep.Factor).step
        val model = step.model as PhoneChallengeModel
        assertThat(step.factor).isEqualTo(MfaFactorId.Phone)
        assertThat(model.phoneNumber).isEqualTo("***9239")
        assertThat(model.resendAvailableIn).isEqualTo(RESEND_SECONDS)

        model.submit("123456")
        runCurrent()

        assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `email code - the stream shows its model, a wrong code and the countdown reach it`() = runTest {
        coEvery { repository.sendEmailCode(EMAIL) } returns Result.Success(true)
        coEvery { repository.verifyCode(EMAIL, "111111") } returns Result.Success(CodeStatus.WrongCode)
        started(EMAIL)

        val step = (stream.step.value as MfaStep.Factor).step
        val model = step.model as EmailChallengeModel
        assertThat(step.factor).isEqualTo(MfaFactorId.Email)
        assertThat(model.address).isEqualTo("j***@example.com")
        assertThat(model.isWrongCode).isFalse()

        model.submit("111111")
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()

        val after = (stream.step.value as MfaStep.Factor).step.model as EmailChallengeModel
        assertThat(after.isWrongCode).isTrue()
        assertThat(after.resendAvailableIn).isEqualTo(RESEND_SECONDS - 2)
    }

    @Test
    fun `authenticator app - the stream shows its model at once, and a code typed in the app's own screen signs in`() =
        runTest {
            val credentials = mockk<Credentials>()
            coEvery { repository.verifyCode(APP, "123456") } returns Result.Success(CodeStatus.Verified(credentials))
            started(APP)

            val step = (stream.step.value as MfaStep.Factor).step
            val model = step.model as TotpChallengeModel
            assertThat(step.factor).isEqualTo(MfaFactorId.Totp)
            assertThat(model.isWrongCode).isFalse()
            assertThat(model.canSwitch).isFalse()

            model.submit("123456")
            runCurrent()

            assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
        }

    @Test
    fun `recovery code - the stream shows the code to save after a right one, and Continue in the app's own screen signs in`() =
        runTest {
            val credentials = mockk<Credentials>()
            coEvery { repository.verifyCode(RECOVERY, "ABCD-1234") } returns Result.Success(CodeStatus.Rotated(NEW_CODE))
            coEvery { repository.confirmRecoveryCode() } returns Result.Success(CodeStatus.Verified(credentials))
            started(RECOVERY)
            val entry = (stream.step.value as MfaStep.Factor).step
            assertThat(entry.factor).isEqualTo(MfaFactorId.RecoveryCode)
            assertThat((entry.model as RecoveryCodeChallengeModel).newCode).isNull()

            (entry.model as RecoveryCodeChallengeModel).submit("ABCD-1234")
            runCurrent()

            val save = (stream.step.value as MfaStep.Factor).step.model as RecoveryCodeChallengeModel
            assertThat(save.newCode).isEqualTo(NEW_CODE)
            assertThat(effects).isEmpty()

            save.confirm()
            runCurrent()

            assertThat(effects).containsExactly(MfaEffect.Authenticated(credentials))
        }

    @Test
    fun `authenticator app - a wrong code reaches the model, and Switch returns to the list`() = runTest {
        coEvery { repository.verifyCode(APP, "111111") } returns Result.Success(CodeStatus.WrongCode)
        started(PHONE, APP, select = APP)
        val model = (stream.step.value as MfaStep.Factor).step.model as TotpChallengeModel

        model.submit("111111")
        runCurrent()

        val after = (stream.step.value as MfaStep.Factor).step.model as TotpChallengeModel
        assertThat(after.isWrongCode).isTrue()

        after.switchFactor()
        runCurrent()

        assertThat(stream.step.value).isInstanceOf(MfaStep.AuthenticatorList::class.java)
    }

    @Test
    fun `set-up - the stream shows the list, then the number, then the code, and each tap reaches the engine`() = runTest {
        coEvery { repository.enrollPhone("+14155550123") } returns
            Result.Success(EnrollmentSent.Sent("+1415*****23", canResend = true))
        val engine = MfaEngine(
            reducer = MfaReducer(emptyList(), listOf(EnrollmentOption.Phone)),
            repository = repository,
            hostScope = backgroundScope,
            onEffect = { effects += it },
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            stream.mirror(engine, onLeave = { left++ })
        }
        engine.start()
        runCurrent()

        val list = stream.step.value as MfaStep.AuthenticatorList
        assertThat(list.model.header).isEqualTo(AuthenticatorListHeader.Enroll)
        list.model.select("phone_enrollment")
        runCurrent()

        val number = (stream.step.value as MfaStep.PhoneEnrollment).model
        number.submit("+14155550123", "United States")
        runCurrent()

        val code = (stream.step.value as MfaStep.Factor).step
        assertThat(code.factor).isEqualTo(MfaFactorId.PhoneEnrollment)
        assertThat((code.model as PhoneChallengeModel).phoneNumber).isEqualTo("+14155550123")

        (code.model as PhoneChallengeModel).edit?.invoke()
        runCurrent()

        val again = (stream.step.value as MfaStep.PhoneEnrollment).model
        assertThat(again.number).isEqualTo("+14155550123")
        assertThat(again.country).isEqualTo("United States")

        again.switchFactor()
        runCurrent()

        assertThat(stream.step.value).isInstanceOf(MfaStep.AuthenticatorList::class.java)
    }

    private fun TestScope.started(vararg factors: MfaFactor, select: MfaFactor? = null): MfaEngine {
        val engine = MfaEngine(
            reducer = MfaReducer(factors.toList()),
            repository = repository,
            hostScope = backgroundScope,
            onEffect = { effects += it },
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            stream.mirror(engine, onLeave = { left++ })
        }
        engine.start()
        if (select != null) engine.onIntent(MfaIntent.SelectFactor(select))
        runCurrent()
        return engine
    }

    private companion object {
        val PHONE = MfaFactor.Push(0, "Jane's phone")
        val TABLET = MfaFactor.Push(1, "Jane's tablet")
        val SMS = MfaFactor.Phone(3, "***9239", PhoneDeliveryMethod.TEXT)
        val EMAIL = MfaFactor.Email(5, "j***@example.com")
        val APP = MfaFactor.AuthenticatorApp
        val RECOVERY = MfaFactor.RecoveryCode
        const val NEW_CODE = "YHARATFUJJKZNV5N3X1L2ZEC"
        const val POLL = 3_000L
        const val RESEND_SECONDS = 60
    }
}
