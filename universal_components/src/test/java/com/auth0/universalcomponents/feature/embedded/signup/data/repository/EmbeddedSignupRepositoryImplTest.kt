package com.auth0.universalcomponents.feature.embedded.signup.data.repository

import com.auth0.android.embedded.EmbeddedAuthClient
import com.auth0.android.embedded.EmbeddedAuthError
import com.auth0.android.embedded.EmbeddedAuthError.InsufficientAuthorization.Reason
import com.auth0.android.embedded.authorize.CredentialRequirement
import com.auth0.android.embedded.authorize.EmbeddedCapability
import com.auth0.android.embedded.authorize.IdentifierType
import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.OtpChannel
import com.auth0.android.embedded.authorize.OtpType
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.embedded.authorize.SignupIdentifier
import com.auth0.android.embedded.passkey.PasskeyRegistration
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.data.FakeRequestImpl
import com.auth0.universalcomponents.data.embeddedauth.EmbeddedAuthSteps
import com.auth0.universalcomponents.data.embeddedauth.InFlightRequest
import com.auth0.universalcomponents.data.embeddedauth.RS256
import com.auth0.universalcomponents.data.embeddedauth.confirmSignup
import com.auth0.universalcomponents.data.embeddedauth.confirmSignupOfferingPasskey
import com.auth0.universalcomponents.data.embeddedauth.failingWith
import com.auth0.universalcomponents.data.embeddedauth.passwordPolicy
import com.auth0.universalcomponents.data.embeddedauth.sdkException
import com.auth0.universalcomponents.data.embeddedauth.sdkInstance
import com.auth0.universalcomponents.data.embeddedauth.signupOffer
import com.auth0.universalcomponents.data.embeddedauth.signupPassword
import com.auth0.universalcomponents.data.embeddedauth.step
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupFailure
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupOpened
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupPasskeyOffer
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.google.common.truth.Truth.assertThat
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier as KindIdentifier

class EmbeddedSignupRepositoryImplTest {

    private lateinit var client: EmbeddedAuthClient
    private lateinit var repository: EmbeddedSignupRepositoryImpl
    private lateinit var mfa: MfaRepository

    @Before
    fun setup() {
        client = mockk()
        mfa = mockk()
        repository = EmbeddedSignupRepositoryImpl(EmbeddedAuthSteps(client), CONNECTION, mfa)
        every { client.authorize(CONNECTION, any(), any(), any()) } returns step(signup(EMAIL to true))
        every { client.signup() } returns step(NextAction.IdentifyEmail)
        every { client.identify(ADDRESS, IdentifierType.EMAIL) } returns step(challengeEmail(at = 0))
        every { client.challengeEmail(any()) } returns step(verifyOtp())
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    // region open

    @Test
    fun `open - blank connection - fails with connection missing and calls nothing`() = runTest {
        val failure = EmbeddedSignupRepositoryImpl(EmbeddedAuthSteps(client), " ", mfa).open().failure()

        assertThat(failure.error).isEqualTo(SignupError.ConnectionMissing)
        verify(exactly = 0) { client.authorize(any(), any(), any(), any()) }
    }

    @Test
    fun `open - tells the server only what these screens can drive`() = runTest {
        repository.open()

        verify {
            client.authorize(
                CONNECTION,
                any(),
                any(),
                setOf(
                    EmbeddedCapability.SIGNUP,
                    EmbeddedCapability.CONFIRM_SIGNUP,
                    EmbeddedCapability.IDENTIFY_EMAIL,
                    EmbeddedCapability.CHALLENGE_EMAIL,
                    EmbeddedCapability.IDENTIFY_PHONE,
                    EmbeddedCapability.CHALLENGE_PHONE,
                    EmbeddedCapability.VERIFY_OTP,
                    EmbeddedCapability.ENROLL_PHONE,
                    EmbeddedCapability.ENROLL_RECOVERY_CODE,
                    EmbeddedCapability.CONFIRM_RECOVERY_CODE,
                ),
            )
        }
    }

    @Test
    fun `open - a sign-up with an email required - starts it and asks for the email`() = runTest {
        assertThat(repository.open().next()).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Email)))
        verify(exactly = 1) { client.signup() }
    }

    @Test
    fun `open - an optional phone besides the email - still asks for the email`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns
            step(signup(EMAIL to true, PHONE to false))

        val opened = repository.open()

        assertThat(opened.next()).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Email)))
        assertThat((opened as Result.Success).data.roles)
            .isEqualTo(SignupRoles(required = listOf(SignupKind.Email), optional = listOf(SignupKind.Phone)))
    }

    @Test
    fun `open - no sign-up offered - is unavailable and starts nothing`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns step(NextAction.IdentifyEmail)

        assertThat(repository.open().failure().error).isEqualTo(SignupError.Unavailable)
        verify(exactly = 0) { client.signup() }
    }

    @Test
    fun `open - a phone required - starts it and asks for the phone`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns step(signup(PHONE to true))
        every { client.signup() } returns step(NextAction.IdentifyPhone)

        assertThat(repository.open().next()).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Phone)))
    }

    @Test
    fun `open - a phone required and an email allowed - starts on the phone, though the email is listed first`() =
        runTest {
            every { client.authorize(CONNECTION, any(), any(), any()) } returns
                step(signup(EMAIL to false, PHONE to true))
            every { client.signup() } returns step(NextAction.IdentifyEmail, NextAction.IdentifyPhone)

            assertThat(repository.open().next())
                .isEqualTo(SignupNext.AskFor(listOf(SignupKind.Phone, SignupKind.Email)))
        }

    @Test
    fun `open - an email required and a phone allowed - starts on the email`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns
            step(signup(EMAIL to true, PHONE to false))
        every { client.signup() } returns step(NextAction.IdentifyPhone, NextAction.IdentifyEmail)

        assertThat(repository.open().next()).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Email, SignupKind.Phone)))
    }

    @Test
    fun `open - a username required - is unavailable, since there is no screen for it`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns
            step(signup(IdentifierType.USERNAME to true))

        assertThat(repository.open().failure().error).isEqualTo(SignupError.Unavailable)
        verify(exactly = 0) { client.signup() }
    }

    @Test
    fun `open - a passkey required - is unavailable and starts nothing, since this flow can't create one`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns
            step(signup(EMAIL to true, passkey = CredentialRequirement.REQUIRED))

        assertThat(repository.open().failure().error).isEqualTo(SignupError.Unavailable)
        verify(exactly = 0) { client.signup() }
    }

    @Test
    fun `open - an email and a phone both required - starts it, with both required`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns
            step(signup(EMAIL to true, PHONE to true))

        val opened = repository.open()

        assertThat((opened as Result.Success).data.roles)
            .isEqualTo(SignupRoles(required = listOf(SignupKind.Email, SignupKind.Phone)))
        verify(exactly = 1) { client.signup() }
    }

    @Test
    fun `open - the server asks for nothing more - there is nothing to do`() = runTest {
        every { client.signup() } returns step()

        assertThat(repository.open().next()).isEqualTo(SignupNext.NothingToDo)
    }

    @Test
    fun `open - every required identifier already verified - the account is ready to create`() = runTest {
        every { client.signup() } returns step(confirmSignup())

        assertThat(repository.open().next()).isEqualTo(SignupNext.ReadyToCreate())
    }

    @Test
    fun `open - the request never arrives - fails with network, and signup is not called`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns failingWith(EmbeddedAuthError.Network)

        assertThat(repository.open().failure().error).isEqualTo(SignupError.Network)
        verify(exactly = 0) { client.signup() }
    }

    @Test
    fun `open - signup fails - names the failure and keeps its cause`() = runTest {
        every { client.signup() } returns failingWith(EmbeddedAuthError.AccessDenied)

        val failure = repository.open().failure()

        assertThat(failure.error).isEqualTo(SignupError.Denied)
        assertThat(failure.cause).isNotNull()
    }

    @Test
    fun `open - the server ends the answer without a menu - fails as unknown, not as a sign-up`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns FakeRequestImpl(response = null)

        assertThat(repository.open().failure().error).isInstanceOf(SignupError.Unknown::class.java)
    }

    @Test
    fun `open again - starts a new session each time`() = runTest {
        repository.open()
        repository.open()

        verify(exactly = 2) { client.authorize(CONNECTION, any(), any(), any()) }
        verify(exactly = 2) { client.signup() }
    }

    // endregion

    // region identify

    @Test
    fun `identify - an email accepted - returns the code the server will send`() = runTest {
        every { client.identify(ADDRESS, IdentifierType.EMAIL) } returns step(challengeEmail(at = 4))

        assertThat(repository.identify(EMAIL_ADDRESS)).isEqualTo(Result.Success(SignupChallenge(index = 4)))
    }

    @Test
    fun `identify - no way to send a code offered - fails with code not sent`() = runTest {
        every { client.identify(ADDRESS, IdentifierType.EMAIL) } returns step(NextAction.IdentifyEmail)

        assertThat(repository.identify(EMAIL_ADDRESS).failure().error).isEqualTo(SignupError.CodeNotSent)
    }

    @Test
    fun `identify - the server calls the email invalid - fails with invalid email`() = runTest {
        every { client.identify(ADDRESS, IdentifierType.EMAIL) } returns failingWith(
            EmbeddedAuthError.InsufficientAuthorization(listOf(NextAction.IdentifyEmail), Reason.NONE),
            code = "insufficient_authorization",
            description = "invalid_email",
        )

        assertThat(repository.identify(EMAIL_ADDRESS).failure().error).isEqualTo(SignupError.InvalidEmail)
    }

    @Test
    fun `identify - sends nothing to the user`() = runTest {
        repository.identify(EMAIL_ADDRESS)

        verify(exactly = 0) { client.challengeEmail(any()) }
    }

    @Test
    fun `identify - a phone accepted - returns the server's mask and the ways it sends, text first`() = runTest {
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns
            step(challengePhone(at = 2, PhoneDeliveryMethod.VOICE, PhoneDeliveryMethod.TEXT))

        assertThat(repository.identify(PHONE_NUMBER)).isEqualTo(
            Result.Success(
                SignupChallenge(
                    index = 2,
                    sentTo = MASKED_NUMBER,
                    deliveries = listOf(PhoneDeliveryMethod.TEXT, PhoneDeliveryMethod.VOICE),
                ),
            ),
        )
    }

    @Test
    fun `identify - a phone that only takes calls - lists the call alone`() = runTest {
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns
            step(challengePhone(at = 0, PhoneDeliveryMethod.VOICE))

        val challenge = (repository.identify(PHONE_NUMBER) as Result.Success).data

        assertThat(challenge.deliveries).containsExactly(PhoneDeliveryMethod.VOICE)
    }

    @Test
    fun `identify - a phone the server hid completely - names none, so the screen shows what was typed`() = runTest {
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns
            step(challengePhone(at = 0, PhoneDeliveryMethod.TEXT, masked = "*********"))

        val challenge = (repository.identify(PHONE_NUMBER) as Result.Success).data

        assertThat(challenge.sentTo).isNull()
    }

    @Test
    fun `identify - a phone with no way to send the code listed - fails with code not sent`() = runTest {
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns step(challengePhone(at = 0))

        assertThat(repository.identify(PHONE_NUMBER).failure().error).isEqualTo(SignupError.CodeNotSent)
    }

    @Test
    fun `identify - a code on offer only for the other kind - fails with code not sent`() = runTest {
        every { client.identify(ADDRESS, IdentifierType.EMAIL) } returns
            step(challengePhone(at = 1, PhoneDeliveryMethod.TEXT))

        assertThat(repository.identify(EMAIL_ADDRESS).failure().error).isEqualTo(SignupError.CodeNotSent)
    }

    @Test
    fun `identify - a code on offer for each kind - returns the one for the kind identified`() = runTest {
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns
            step(challengeEmail(at = 0), challengePhone(at = 1, PhoneDeliveryMethod.TEXT))

        val challenge = (repository.identify(PHONE_NUMBER) as Result.Success).data

        assertThat(challenge.index).isEqualTo(1)
        assertThat(challenge.deliveries).containsExactly(PhoneDeliveryMethod.TEXT)
    }

    @Test
    fun `identify - the server calls the phone invalid - fails with invalid phone`() = runTest {
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns failingWith(
            EmbeddedAuthError.InsufficientAuthorization(listOf(NextAction.IdentifyPhone), Reason.INVALID_PHONE),
            code = "insufficient_authorization",
            description = "invalid_phone",
        )

        assertThat(repository.identify(PHONE_NUMBER).failure().error).isEqualTo(SignupError.InvalidPhone)
    }

    // endregion

    // region sendCode

    @Test
    fun `sendCode - sends the code the challenge stands for`() = runTest {
        assertThat(repository.sendCode(SignupChallenge(index = 2), delivery = null)).isEqualTo(Result.Success(Unit))
        verify(exactly = 1) { client.challengeEmail(2) }
    }

    @Test
    fun `sendCode - a phone's code - goes the way given, and never by email`() = runTest {
        every { client.challengePhone(any(), any()) } returns step(verifyOtp())

        repository.sendCode(SignupChallenge(index = 3), PhoneDeliveryMethod.VOICE)
        repository.sendCode(SignupChallenge(index = 3), PhoneDeliveryMethod.TEXT)

        verify(exactly = 1) { client.challengePhone(3, PhoneDeliveryMethod.VOICE) }
        verify(exactly = 1) { client.challengePhone(3, PhoneDeliveryMethod.TEXT) }
        verify(exactly = 0) { client.challengeEmail(any()) }
    }

    @Test
    fun `sendCode - a phone's code can't be sent - fails with the reason`() = runTest {
        every { client.challengePhone(any(), any()) } returns failingWith(EmbeddedAuthError.Network)

        val failure = repository.sendCode(SignupChallenge(index = 0), PhoneDeliveryMethod.TEXT).failure()

        assertThat(failure.error).isEqualTo(SignupError.Network)
    }

    @Test
    fun `sendCode - again - is the same call`() = runTest {
        repository.sendCode(SignupChallenge(index = 2), delivery = null)
        repository.sendCode(SignupChallenge(index = 2), delivery = null)

        verify(exactly = 2) { client.challengeEmail(2) }
    }

    @Test
    fun `sendCode - too many codes requested - fails with it`() = runTest {
        every { client.challengeEmail(any()) } returns
            failingWith(EmbeddedAuthError.TooManyResendAttempts)

        assertThat(repository.sendCode(SignupChallenge(index = 0), delivery = null).failure().error)
            .isEqualTo(SignupError.TooManyCodesRequested)
    }

    @Test
    fun `sendCode - the connection drops - fails with network`() = runTest {
        every { client.challengeEmail(any()) } returns failingWith(EmbeddedAuthError.Network)

        assertThat(repository.sendCode(SignupChallenge(index = 0), delivery = null).failure().error)
            .isEqualTo(SignupError.Network)
    }

    // endregion

    // region a session that ended

    @Test
    fun `identify - after a code timed out - opens a new sign-up first, so Edit then Continue works`() = runTest {
        phoneSignup()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns failingWith(EmbeddedAuthError.ChallengeExpired)
        repository.open()
        // The SDK closes its session with the expired code.
        assertThat(repository.verify(CODE).failure().error).isEqualTo(SignupError.CodeExpired)

        val identified = repository.identify(PHONE_NUMBER)

        assertThat(identified).isInstanceOf(Result.Success::class.java)
        verify(exactly = 2) { client.authorize(CONNECTION, any(), any(), any()) }
        verify(exactly = 2) { client.signup() }
        verifyOrder {
            client.verifyOtp(CODE, OtpType.OOB)
            client.authorize(CONNECTION, any(), any(), any())
            client.signup()
            client.identify(NUMBER, IdentifierType.PHONE)
        }
    }

    @Test
    fun `identify - starting over, after a verified code - opens a new sign-up first`() = runTest {
        phoneSignup()
        repository.open()

        val identified = repository.identify(PHONE_NUMBER, startsOver = true)

        assertThat(identified).isInstanceOf(Result.Success::class.java)
        verify(exactly = 2) { client.authorize(CONNECTION, any(), any(), any()) }
        verifyOrder {
            client.signup()
            client.signup()
            client.identify(NUMBER, IdentifierType.PHONE)
        }
    }

    @Test
    fun `identify - after a failure that leaves the session - does not open again`() = runTest {
        phoneSignup()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns failingWith(EmbeddedAuthError.Network)
        repository.open()
        repository.verify(CODE)

        repository.identify(PHONE_NUMBER)

        verify(exactly = 1) { client.authorize(CONNECTION, any(), any(), any()) }
    }

    @Test
    fun `identify - after a wrong code, which the user can fix - does not open again`() = runTest {
        phoneSignup()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns
            step(NextAction.IdentifyPhone, reason = Reason.INVALID_CODE)
        repository.open()
        repository.verify(CODE)

        repository.identify(PHONE_NUMBER)

        verify(exactly = 1) { client.authorize(CONNECTION, any(), any(), any()) }
    }

    @Test
    fun `identify - after opening failed - opens again, since there is no session to use`() = runTest {
        phoneSignup()
        every { client.authorize(CONNECTION, any(), any(), any()) } returnsMany
            listOf(failingWith(EmbeddedAuthError.Network), step(signup(PHONE to true)))
        assertThat(repository.open().failure().error).isEqualTo(SignupError.Network)

        val identified = repository.identify(PHONE_NUMBER)

        assertThat(identified).isInstanceOf(Result.Success::class.java)
        verify(exactly = 2) { client.authorize(CONNECTION, any(), any(), any()) }
    }

    @Test
    fun `identify - the new sign-up is no longer offered - fails as unavailable and identifies nothing`() = runTest {
        phoneSignup()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns failingWith(EmbeddedAuthError.ChallengeExpired)
        repository.open()
        repository.verify(CODE)
        every { client.authorize(CONNECTION, any(), any(), any()) } returns step(NextAction.IdentifyPhone)

        assertThat(repository.identify(PHONE_NUMBER).failure().error).isEqualTo(SignupError.Unavailable)
        verify(exactly = 0) { client.identify(any(), any()) }
    }

    // endregion

    // region replaceExpiredCode

    /** A sign-up that requires a phone, which takes texts and calls. */
    private fun phoneSignup() {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns step(signup(PHONE to true))
        every { client.signup() } returns step(NextAction.IdentifyPhone)
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns
            step(challengePhone(at = 1, PhoneDeliveryMethod.TEXT, PhoneDeliveryMethod.VOICE))
        every { client.challengePhone(any(), any()) } returns step(verifyOtp())
    }

    @Test
    fun `replaceExpiredCode - starts a new sign-up for the same number and sends the code the way given`() = runTest {
        phoneSignup()

        val replaced = repository.replaceExpiredCode(PHONE_NUMBER, PhoneDeliveryMethod.VOICE)

        assertThat(replaced).isEqualTo(
            Result.Success(
                SignupChallenge(1, MASKED_NUMBER, listOf(PhoneDeliveryMethod.TEXT, PhoneDeliveryMethod.VOICE)),
            ),
        )
        verifyOrder {
            client.authorize(CONNECTION, any(), any(), any())
            client.signup()
            client.identify(NUMBER, IdentifierType.PHONE)
            client.challengePhone(1, PhoneDeliveryMethod.VOICE)
        }
    }

    @Test
    fun `replaceExpiredCode - the connection drops while opening - fails with network and goes no further`() = runTest {
        phoneSignup()
        every { client.authorize(CONNECTION, any(), any(), any()) } returns failingWith(EmbeddedAuthError.Network)

        assertThat(repository.replaceExpiredCode(PHONE_NUMBER, PhoneDeliveryMethod.TEXT).failure().error)
            .isEqualTo(SignupError.Network)
        verify(exactly = 0) { client.identify(any(), any()) }
        verify(exactly = 0) { client.challengePhone(any(), any()) }
    }

    @Test
    fun `replaceExpiredCode - the sign-up is no longer offered - is unavailable`() = runTest {
        phoneSignup()
        every { client.authorize(CONNECTION, any(), any(), any()) } returns step(NextAction.IdentifyPhone)

        assertThat(repository.replaceExpiredCode(PHONE_NUMBER, PhoneDeliveryMethod.TEXT).failure().error)
            .isEqualTo(SignupError.Unavailable)
    }

    @Test
    fun `replaceExpiredCode - the number is refused - fails with it and sends nothing`() = runTest {
        phoneSignup()
        every { client.identify(NUMBER, IdentifierType.PHONE) } returns step(NextAction.IdentifyPhone)

        assertThat(repository.replaceExpiredCode(PHONE_NUMBER, PhoneDeliveryMethod.TEXT).failure().error)
            .isEqualTo(SignupError.CodeNotSent)
        verify(exactly = 0) { client.challengePhone(any(), any()) }
    }

    @Test
    fun `replaceExpiredCode - the new code can't be sent - fails with the reason`() = runTest {
        phoneSignup()
        every { client.challengePhone(any(), any()) } returns
            failingWith(EmbeddedAuthError.TooManyResendAttempts)

        assertThat(repository.replaceExpiredCode(PHONE_NUMBER, PhoneDeliveryMethod.TEXT).failure().error)
            .isEqualTo(SignupError.TooManyCodesRequested)
    }

    // endregion

    // region verify

    @Test
    fun `verify - after a required phone, the phone is asked for first, though the email is listed first`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns step(signup(EMAIL to false, PHONE to true))
        every { client.signup() } returns step(NextAction.IdentifyPhone)
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(NextAction.IdentifyEmail, NextAction.IdentifyPhone)
        repository.open()

        val askFor = SignupNext.AskFor(listOf(SignupKind.Phone, SignupKind.Email))
        assertThat(repository.verify(CODE)).isEqualTo(Result.Success(SignupProgress.Continue(askFor)))
    }

    @Test
    fun `verify - the email already has an account - signs that user in`() = runTest {
        val credentials = mockk<Credentials>()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns FakeRequestImpl(response = credentials)

        assertThat(repository.verify(CODE)).isEqualTo(Result.Success(SignupProgress.SignedIn(credentials)))
    }

    @Test
    fun `verify - the account exists with no second factor, and only a set-up is asked for - fails with the set-up, and keeps the session`() =
        runTest {
            every { client.verifyOtp(CODE, OtpType.OOB) } returns step(enrollPhone(PhoneDeliveryMethod.TEXT))
            repository.open()

            assertThat(repository.verify(CODE).failure().error)
                .isEqualTo(SignupError.SetUpRequired(listOf(EnrollmentOption.Phone)))

            repository.identify(EMAIL_ADDRESS)
            verify(exactly = 1) { client.authorize(CONNECTION, any(), any(), any()) }
        }

    @Test
    fun `verify - a set-up offered beside what a sign-up asks for - is not handed over, so no account is left half made`() =
        runTest {
            every { client.verifyOtp(CODE, OtpType.OOB) } returns
                step(confirmSignup(), enrollPhone(PhoneDeliveryMethod.TEXT))

            assertThat(repository.verify(CODE)).isInstanceOf(Result.Success::class.java)
        }

    @Test
    fun `verify - every required identifier verified - the account is ready to create`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(confirmSignup())

        assertThat(repository.verify(CODE))
            .isEqualTo(Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate())))
    }

    @Test
    fun `verify - an email sign-up whose account takes a password - the password comes with it`() = runTest {
        val password = signupPassword()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(confirmSignup(password))
        repository.open()

        assertThat(repository.verify(CODE))
            .isEqualTo(Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy()))))
    }

    @Test
    fun `verify - the server asks for the email again - asks for it`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(NextAction.IdentifyEmail)

        assertThat(repository.verify(CODE))
            .isEqualTo(Result.Success(SignupProgress.Continue(SignupNext.AskFor(listOf(SignupKind.Email)))))
    }

    @Test
    fun `verify - the server asks for nothing - there is nothing to do`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step()

        assertThat(repository.verify(CODE))
            .isEqualTo(Result.Success(SignupProgress.Continue(SignupNext.NothingToDo)))
    }

    @Test
    fun `verify - a wrong code, by either reason - fails with invalid code`() = runTest {
        listOf(Reason.INVALID_CODE, Reason.INVALID_IDENTIFIER_OR_CODE).forEach { reason ->
            every { client.verifyOtp(CODE, OtpType.OOB) } returns step(NextAction.IdentifyEmail, reason = reason)

            assertThat(repository.verify(CODE).failure().error).isEqualTo(SignupError.InvalidCode)
        }
    }

    @Test
    fun `verify - too many wrong codes - fails with it`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns failingWith(EmbeddedAuthError.TooManyWrongOtpAttempts)

        assertThat(repository.verify(CODE).failure().error).isEqualTo(SignupError.TooManyWrongCodes)
    }

    @Test
    fun `verify - the code expired - fails with it`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns failingWith(EmbeddedAuthError.ChallengeExpired)

        assertThat(repository.verify(CODE).failure().error).isEqualTo(SignupError.CodeExpired)
    }

    @Test
    fun `verify - the connection drops - fails with network`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns failingWith(EmbeddedAuthError.Network)

        assertThat(repository.verify(CODE).failure().error).isEqualTo(SignupError.Network)
    }

    // endregion

    // region createAccount

    @Test
    fun `createAccount - confirmed - returns the credentials`() = runTest {
        val credentials = mockk<Credentials>()
        every { client.confirmSignup() } returns FakeRequestImpl(response = credentials)

        assertThat(repository.createAccount()).isEqualTo(Result.Success(credentials))
    }

    @Test
    fun `a sign-up whose account step offers a passkey - never touches it, and creates the account as before`() = runTest {
        val credentials = mockk<Credentials>()
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(confirmSignupOfferingPasskey())
        every { client.confirmSignup() } returns FakeRequestImpl(response = credentials)

        val verified = repository.verify(CODE)
        val created = repository.createAccount()

        assertThat(verified).isEqualTo(Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate())))
        assertThat(created).isEqualTo(Result.Success(credentials))
        verify(exactly = 0) { client.confirmSignup(any<PasskeyRegistration>()) }
    }

    @Test
    fun `createAccount - with a password - sends it with the confirmation`() = runTest {
        val credentials = mockk<Credentials>()
        every { client.confirmSignup(PASSWORD) } returns FakeRequestImpl(response = credentials)

        assertThat(repository.createAccount(PASSWORD)).isEqualTo(Result.Success(credentials))
        verify(exactly = 1) { client.confirmSignup(PASSWORD) }
    }

    @Test
    fun `createAccount - a password the policy refuses - fails with a fixable error and keeps the session`() = runTest {
        val credentials = mockk<Credentials>()
        every { client.confirmSignup(PASSWORD) } returns
            step(confirmSignup(signupPassword()), reason = Reason.INVALID_PASSWORD)
        every { client.confirmSignup(OTHER_PASSWORD) } returns FakeRequestImpl(response = credentials)

        assertThat(repository.createAccount(PASSWORD).failure().error).isEqualTo(SignupError.InvalidPassword)
        assertThat(repository.createAccount(OTHER_PASSWORD)).isEqualTo(Result.Success(credentials))
        verify(exactly = 0) { client.authorize(any(), any(), any(), any()) }
    }

    @Test
    fun `createAccount - a password where the connection takes none - fails on its own, and keeps the session`() =
        runTest {
            val credentials = mockk<Credentials>()
            every { client.confirmSignup(PASSWORD) } returns
                step(confirmSignup(), reason = Reason.PASSWORD_NOT_ACCEPTED)
            every { client.confirmSignup() } returns FakeRequestImpl(response = credentials)

            assertThat(repository.createAccount(PASSWORD).failure().error).isEqualTo(SignupError.PasswordNotAccepted)
            assertThat(repository.createAccount()).isEqualTo(Result.Success(credentials))
            repository.identify(EMAIL_ADDRESS)
            verify(exactly = 0) { client.authorize(any(), any(), any(), any()) }
        }

    @Test
    fun `createAccount - no password where one is required - fails with a fixable error`() = runTest {
        every { client.confirmSignup() } returns
            step(confirmSignup(signupPassword()), reason = Reason.PASSWORD_REQUIRED)

        assertThat(repository.createAccount().failure().error).isEqualTo(SignupError.PasswordRequired)
    }

    @Test
    fun `createAccount - a password found in a data breach - ends the sign-up`() = runTest {
        every { client.confirmSignup(PASSWORD) } returns failingWith(EmbeddedAuthError.PasswordLeaked)

        assertThat(repository.createAccount(PASSWORD).failure().error).isEqualTo(SignupError.PasswordLeaked)
    }

    @Test
    fun `createAccount - the tenant wants more, a second factor say - fails with more steps required`() = runTest {
        every { client.confirmSignup() } returns step(NextAction.IdentifyEmail)

        assertThat(repository.createAccount().failure().error).isEqualTo(SignupError.MoreStepsRequired)
    }

    @Test
    fun `createAccount - the tenant asks for a phone to be set up - fails with the set-up, and keeps the session`() =
        runTest {
            every { client.confirmSignup() } returns step(enrollPhone(PhoneDeliveryMethod.TEXT))
            repository.open()

            assertThat(repository.createAccount().failure().error)
                .isEqualTo(SignupError.SetUpRequired(listOf(EnrollmentOption.Phone)))

            // The session lives on in MFA: asking again is not a new sign-up, so nothing is opened.
            repository.identify(EMAIL_ADDRESS)
            verify(exactly = 1) { client.authorize(CONNECTION, any(), any(), any()) }
        }

    @Test
    fun `createAccount - the tenant asks only for a phone that can only be called - is more than a sign-up gives`() =
        runTest {
            every { client.confirmSignup() } returns step(enrollPhone(PhoneDeliveryMethod.VOICE))

            assertThat(repository.createAccount().failure().error).isEqualTo(SignupError.MoreStepsRequired)
        }

    @Test
    fun `createAccountWithPasskey - the tenant asks for a phone to be set up - fails with the set-up, and keeps the session`() =
        runTest {
            every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
                step(enrollPhone(PhoneDeliveryMethod.TEXT))
            val offering = offeringPasskeys()
            offering.open()

            assertThat(offering.createAccountWithPasskey(REGISTRATION).failure().error)
                .isEqualTo(SignupError.SetUpRequired(listOf(EnrollmentOption.Phone)))

            offering.identify(EMAIL_ADDRESS)
            verify(exactly = 1) { client.authorize(CONNECTION, any(), any(), any()) }
        }

    @Test
    fun `a set-up to run - is no ending, so nothing that checks for one takes it for one`() = runTest {
        every { client.confirmSignup() } returns step(enrollPhone(PhoneDeliveryMethod.TEXT))

        val error = repository.createAccount().failure().error

        assertThat(error).isInstanceOf(SignupError.SetUpRequired::class.java)
        assertThat(error).isNotInstanceOf(SignupError.Fatal::class.java)
        assertThat(error).isNotInstanceOf(SignupError.Fixable::class.java)
        assertThat(error).isNotInstanceOf(SignupError.Transient::class.java)
    }

    @Test
    fun `mfaRepository - is the one the module built on this sign-up's own session`() {
        assertThat(repository.mfaRepository()).isSameInstanceAs(mfa)
    }

    @Test
    fun `createAccount - the connection drops - fails with network`() = runTest {
        every { client.confirmSignup() } returns failingWith(EmbeddedAuthError.Network)

        assertThat(repository.createAccount().failure().error).isEqualTo(SignupError.Network)
    }

    @Test
    fun `createAccount - refused, a pre-registration Action say - fails with denied`() = runTest {
        every { client.confirmSignup() } returns failingWith(EmbeddedAuthError.AccessDenied)

        assertThat(repository.createAccount().failure().error).isEqualTo(SignupError.Denied)
    }

    // endregion

    // region a passkey

    @Test
    fun `open - a passkey required, the app offering passkeys - opens, and says the passkey is required`() = runTest {
        every { client.authorize(CONNECTION, any(), any(), any()) } returns
            step(signup(EMAIL to true, passkey = CredentialRequirement.REQUIRED))

        val opened = offeringPasskeys().open()

        assertThat((opened as Result.Success).data.roles)
            .isEqualTo(SignupRoles(required = listOf(SignupKind.Email), requiresPasskey = true))
    }

    @Test
    fun `verify - the app offering passkeys, the account step offers one - the offer comes with it`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(confirmSignupOfferingPasskey(requestJson = OFFER))

        assertThat(offeringPasskeys().verify(CODE)).isEqualTo(
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(passkey = SignupPasskeyOffer(OFFER)))),
        )
    }

    @Test
    fun `verify - a malformed passkey offer, which the SDK drops - the account is created without one`() = runTest {
        every { client.verifyOtp(CODE, OtpType.OOB) } returns step(confirmSignup(signupPassword()))

        assertThat(offeringPasskeys().verify(CODE)).isEqualTo(
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy()))),
        )
    }

    @Test
    fun `createAccountWithPasskey - the server accepts it - returns the credentials`() = runTest {
        val credentials = mockk<Credentials>()
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
            FakeRequestImpl(response = credentials)

        assertThat(offeringPasskeys().createAccountWithPasskey(REGISTRATION)).isEqualTo(Result.Success(credentials))
    }

    @Test
    fun `createAccountWithPasskey - the server refuses it with a new offer - fails with it, and keeps the session`() =
        runTest {
            val passkeys = offeringPasskeys()
            every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns step(
                confirmSignupOfferingPasskey(requestJson = NEW_OFFER),
                reason = Reason.PASSKEY_REGISTRATION_FAILED,
            )

            val failure = passkeys.createAccountWithPasskey(REGISTRATION).failure()
            passkeys.identify(EMAIL_ADDRESS)

            assertThat(failure.error).isEqualTo(SignupError.PasskeyRejected(SignupPasskeyOffer(NEW_OFFER)))
            verify(exactly = 0) { client.authorize(any(), any(), any(), any()) }
        }

    @Test
    fun `createAccountWithPasskey - the server refuses it and offers none - fails with no new offer`() = runTest {
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
            step(confirmSignup(), reason = Reason.PASSKEY_REGISTRATION_FAILED)

        assertThat(offeringPasskeys().createAccountWithPasskey(REGISTRATION).failure().error)
            .isEqualTo(SignupError.PasskeyRejected(next = null))
    }

    @Test
    fun `createAccountWithPasskey - the new offer has no ES256 key - it is left out`() = runTest {
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns step(
            confirmSignupOfferingPasskey(requestJson = NEW_OFFER, algorithms = listOf(RS256)),
            reason = Reason.PASSKEY_REGISTRATION_FAILED,
        )

        assertThat(offeringPasskeys().createAccountWithPasskey(REGISTRATION).failure().error)
            .isEqualTo(SignupError.PasskeyRejected(next = null))
    }

    @Test
    fun `createAccountWithPasskey - the SDK refuses the registration unsent - fails, and keeps the session`() =
        runTest {
            val passkeys = offeringPasskeys()
            every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
                failingWith(EmbeddedAuthError.InvalidInput, description = "Unreadable: $REGISTRATION")

            val failure = passkeys.createAccountWithPasskey(REGISTRATION).failure()
            passkeys.identify(EMAIL_ADDRESS)

            assertThat(failure.error).isEqualTo(SignupError.PasskeyNotCreated)
            // The SDK's own words may repeat the registration, so they are not the cause that gets logged.
            assertThat(failure.cause).isNotNull()
            assertThat(failure.cause?.message).doesNotContain(REGISTRATION)
            verify(exactly = 0) { client.authorize(any(), any(), any(), any()) }
        }

    @Test
    fun `createAccountWithPasskey - the server wants a password after all - fails with password required`() = runTest {
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
            step(confirmSignup(signupPassword()), reason = Reason.PASSWORD_REQUIRED)

        assertThat(offeringPasskeys().createAccountWithPasskey(REGISTRATION).failure().error)
            .isEqualTo(SignupError.PasswordRequired)
    }

    @Test
    fun `createAccountWithPasskey - the tenant wants more, a second factor say - ends the sign-up`() = runTest {
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns step(verifyOtp())

        assertThat(offeringPasskeys().createAccountWithPasskey(REGISTRATION).failure().error)
            .isEqualTo(SignupError.MoreStepsRequired)
    }

    @Test
    fun `createAccountWithPasskey - the connection drops - fails with network, and keeps the session`() = runTest {
        val passkeys = offeringPasskeys()
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
            failingWith(EmbeddedAuthError.Network)

        val failure = passkeys.createAccountWithPasskey(REGISTRATION).failure()
        passkeys.identify(EMAIL_ADDRESS)

        assertThat(failure.error).isEqualTo(SignupError.Network)
        verify(exactly = 0) { client.authorize(any(), any(), any(), any()) }
    }

    @Test
    fun `createAccountWithPasskey - refused before the account existed - fails with denied`() = runTest {
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
            failingWith(EmbeddedAuthError.AccessDenied)

        assertThat(offeringPasskeys().createAccountWithPasskey(REGISTRATION).failure().error)
            .isEqualTo(SignupError.Denied)
    }

    @Test
    fun `createAccountWithPasskey - the server fails - ends the sign-up`() = runTest {
        every { client.confirmSignup(PasskeyRegistration(REGISTRATION)) } returns
            failingWith(EmbeddedAuthError.InvalidRequest, statusCode = 503)

        assertThat(offeringPasskeys().createAccountWithPasskey(REGISTRATION).failure().error)
            .isEqualTo(SignupError.Ended)
    }

    @Test
    fun `a refused passkey - never prints the offer`() {
        assertThat(SignupFailure(SignupError.PasskeyRejected(SignupPasskeyOffer(NEW_OFFER))).toString())
            .doesNotContain(NEW_OFFER)
    }

    // endregion

    // region one call at a time

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `two calls at once - the second waits for the whole of the first, not only its current step`() = runTest {
        val signingUp = InFlightRequest<Void?>()
        every { client.signup() } returns signingUp
        val opening = launch { repository.open() }
        runCurrent()

        val identifying = launch { repository.identify(EMAIL_ADDRESS) }
        runCurrent()
        assertThat(identifying.isCompleted).isFalse()
        signingUp.fail(
            sdkException(
                EmbeddedAuthError.InsufficientAuthorization(listOf(NextAction.IdentifyEmail), Reason.NONE),
                code = "insufficient_authorization",
            ),
        )
        advanceUntilIdle()

        assertThat(opening.isCompleted).isTrue()
        assertThat(identifying.isCompleted).isTrue()
        verify(exactly = 1) { client.identify(ADDRESS, IdentifierType.EMAIL) }
    }

    // endregion

    private fun signup(
        vararg identifiers: Pair<IdentifierType, Boolean>,
        passkey: CredentialRequirement = CredentialRequirement.NONE,
    ): NextAction.Signup =
        signupOffer(
            identifiers.map { (type, required) ->
                sdkInstance<SignupIdentifier>(IdentifierType::class.java to type, Boolean::class.java to required)
            },
            passkey = passkey,
        )

    private fun offeringPasskeys() =
        EmbeddedSignupRepositoryImpl(EmbeddedAuthSteps(client), CONNECTION, mfa, offersPasskey = true)

    private fun challengeEmail(at: Int): NextAction.ChallengeEmail =
        sdkInstance(Int::class.java to at, String::class.java to MASKED_ADDRESS)

    private fun challengePhone(
        at: Int,
        vararg ways: PhoneDeliveryMethod,
        masked: String = MASKED_NUMBER,
    ): NextAction.ChallengePhone =
        sdkInstance(Int::class.java to at, String::class.java to masked, List::class.java to ways.toList())

    private fun enrollPhone(vararg ways: PhoneDeliveryMethod): NextAction.EnrollPhone =
        sdkInstance(List::class.java to ways.toList())

    private fun verifyOtp(): NextAction.VerifyOtp =
        sdkInstance(
            OtpChannel::class.java to OtpChannel.EMAIL,
            String::class.java to MASKED_ADDRESS,
        )

    private companion object {
        val EMAIL = IdentifierType.EMAIL
        val PHONE = IdentifierType.PHONE
        const val CONNECTION = "Username-Password-Authentication"
        const val ADDRESS = "jane@example.com"
        const val MASKED_ADDRESS = "j***@example.com"
        const val NUMBER = "+15551234567"
        const val MASKED_NUMBER = "+1XXXXXX4567"
        const val CODE = "123456"
        const val PASSWORD = "correct horse 7"
        const val OTHER_PASSWORD = "battery staple 8"
        const val REGISTRATION = """{"id":"credential"}"""
        const val OFFER = """{"challenge":"first"}"""
        const val NEW_OFFER = """{"challenge":"second"}"""
        val EMAIL_ADDRESS = KindIdentifier(SignupKind.Email, ADDRESS)
        val PHONE_NUMBER = KindIdentifier(SignupKind.Phone, NUMBER)
    }
}

/** Every failure comes back from a repository as a [SignupFailure], never thrown. */
private fun Result<*, SignupFailure>.failure(): SignupFailure {
    assertThat(this).isInstanceOf(Result.Error::class.java)
    return (this as Result.Error).error
}

private fun Result<SignupOpened, SignupFailure>.next(): SignupNext {
    assertThat(this).isInstanceOf(Result.Success::class.java)
    return (this as Result.Success).data.next
}
