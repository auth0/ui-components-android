package com.auth0.universalcomponents.feature.mfachallenge.data.repository

import com.auth0.android.embedded.EmbeddedAuthClient
import com.auth0.android.embedded.EmbeddedAuthError
import com.auth0.android.embedded.EmbeddedAuthError.InsufficientAuthorization.Reason
import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.OtpChannel
import com.auth0.android.embedded.authorize.OtpType
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.data.FakeRequestImpl
import com.auth0.universalcomponents.data.embeddedauth.EmbeddedAuthSteps
import com.auth0.universalcomponents.data.embeddedauth.failingWith
import com.auth0.universalcomponents.data.embeddedauth.sdkInstance
import com.auth0.universalcomponents.data.embeddedauth.step
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.data.mapper.toEnrollmentOptions
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.CodeStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentRefusal
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentSent
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.google.common.truth.Truth.assertThat
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class MfaRepositoryEnrollmentTest {

    private lateinit var client: EmbeddedAuthClient
    private lateinit var repository: MfaRepositoryImpl

    @Before
    fun setup() {
        client = mockk()
        repository = MfaRepositoryImpl(EmbeddedAuthSteps(client))
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `enrollPhone - sent by text - to the number the server hides`() = runTest {
        every { client.enrollPhone(NUMBER, PhoneDeliveryMethod.TEXT) } returns
            step(verifyOtp(OtpChannel.SMS), enrollPhone(PhoneDeliveryMethod.TEXT))

        assertThat(repository.enrollPhone(NUMBER)).isEqualTo(Result.Success(EnrollmentSent.Sent(MASKED)))
    }

    @Test
    fun `enrollPhone - sent, with the phone not offered again - is a send all the same`() = runTest {
        every { client.enrollPhone(NUMBER, PhoneDeliveryMethod.TEXT) } returns step(verifyOtp(OtpChannel.SMS))

        assertThat(repository.enrollPhone(NUMBER)).isEqualTo(Result.Success(EnrollmentSent.Sent(MASKED)))
    }

    @Test
    fun `enrollPhone - an authenticator app asked for first - is not the code just sent`() = runTest {
        every { client.enrollPhone(NUMBER, PhoneDeliveryMethod.TEXT) } returns
            step(verifyOtp(OtpChannel.TOTP), verifyOtp(OtpChannel.SMS), enrollPhone(PhoneDeliveryMethod.TEXT))

        assertThat(repository.enrollPhone(NUMBER))
            .isEqualTo(Result.Success(EnrollmentSent.Sent(MASKED)))
    }

    @Test
    fun `enrollPhone - a number the server refuses - is an answer, read from the reason`() = runTest {
        every { client.enrollPhone(NUMBER, PhoneDeliveryMethod.TEXT) } returns
            step(enrollPhone(PhoneDeliveryMethod.TEXT), reason = Reason.INVALID_PHONE)

        assertThat(repository.enrollPhone(NUMBER))
            .isEqualTo(Result.Success(EnrollmentSent.Refused(EnrollmentRefusal.InvalidPhone)))
    }

    @Test
    fun `enrollPhone - too many requests - is an answer`() = runTest {
        every { client.enrollPhone(NUMBER, PhoneDeliveryMethod.TEXT) } returns
            step(enrollPhone(PhoneDeliveryMethod.TEXT), reason = Reason.TOO_MANY_REQUESTS)

        assertThat(repository.enrollPhone(NUMBER))
            .isEqualTo(Result.Success(EnrollmentSent.Refused(EnrollmentRefusal.TooManyRequests)))
    }

    @Test
    fun `enrollPhone - no code asked for - fails as unexpected`() = runTest {
        every { client.enrollPhone(NUMBER, PhoneDeliveryMethod.TEXT) } returns step(enrollPhone(PhoneDeliveryMethod.TEXT))

        assertThat(repository.enrollPhone(NUMBER).mfaError()).isInstanceOf(MfaError.Unexpected::class.java)
    }

    @Test
    fun `enrollPhone - too many second factors, a lost connection, an ended session - are their own errors`() = runTest {
        listOf(
            EmbeddedAuthError.TooManyAuthenticators to MfaError.TooManyAuthenticators::class.java,
            EmbeddedAuthError.Network to MfaError.Network::class.java,
            EmbeddedAuthError.SessionExpired to MfaError.TokenInvalid::class.java,
        ).forEach { (sdkError, mfaError) ->
            every { client.enrollPhone(NUMBER, PhoneDeliveryMethod.TEXT) } returns failingWith(sdkError)

            assertThat(repository.enrollPhone(NUMBER).mfaError()).isInstanceOf(mfaError)
        }
    }

    @Test
    fun `verifyCode - the new phone's code - signs in, or says wrong, and nothing else is expected yet`() = runTest {
        val credentials = mockk<Credentials>()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns FakeRequestImpl(response = credentials)
        assertThat(repository.verifyCode(PHONE, CODE)).isEqualTo(Result.Success(CodeStatus.Verified(credentials)))

        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(reason = Reason.INVALID_CODE)
        assertThat(repository.verifyCode(PHONE, CODE)).isEqualTo(Result.Success(CodeStatus.WrongCode))

        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(NextAction.EnrollRecoveryCode)
        assertThat(repository.verifyCode(PHONE, CODE).mfaError()).isInstanceOf(MfaError.Unexpected::class.java)
    }

    @Test
    fun `verifyCode - the new phone's code, once the set-up has expired - is an expired code`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(reason = Reason.ENROLLMENT_EXPIRED)

        assertThat(repository.verifyCode(PHONE, CODE).mfaError()).isInstanceOf(MfaError.TokenExpired::class.java)
    }

    @Test
    fun `toEnrollmentOptions - a phone the server texts is one option, and a call-only phone or anything else is left out`() {
        val options = listOf(
            enrollPhone(PhoneDeliveryMethod.TEXT, PhoneDeliveryMethod.VOICE),
            NextAction.EnrollTotp,
            enrollPhone(),
            enrollPhone(PhoneDeliveryMethod.VOICE),
        ).toEnrollmentOptions()

        assertThat(options).containsExactly(EnrollmentOption.Phone)
    }

    private fun verifyOtp(channel: OtpChannel): NextAction.VerifyOtp =
        sdkInstance(OtpChannel::class.java to channel, String::class.java to MASKED)

    private fun enrollPhone(vararg ways: PhoneDeliveryMethod): NextAction.EnrollPhone =
        sdkInstance(List::class.java to ways.toList())

    private fun Result<*, MfaError>.mfaError(): MfaError = (this as Result.Error).error

    private companion object {
        const val NUMBER = "+14155550123"
        const val MASKED = "+1415*****23"
        const val CODE = "123456"
        val PHONE = MfaFactor.EnrolledPhone(NUMBER, null, MASKED)
    }
}
