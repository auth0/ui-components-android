package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.data.embeddedauth.passwordPolicy
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupFailure
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupOpened
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupPasskeyOffer
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.auth0.universalcomponents.feature.embedded.signup.domain.repository.EmbeddedSignupRepository
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.CodeStatus
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentSent
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaIntent
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaRound
import com.auth0.universalcomponents.feature.mfachallenge.presentation.MfaState
import com.auth0.universalcomponents.utils.PasskeyCreation
import com.google.common.truth.Truth.assertThat
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class SignupViewModelTest {

    private lateinit var repository: EmbeddedSignupRepository
    private lateinit var viewModel: SignupViewModel

    private val testDispatcher = StandardTestDispatcher()
    private val credentials = mockk<Credentials>()
    private val mfaRepository = mockk<MfaRepository>()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = mockk()
        coEvery { repository.open() } returns opened(SignupKind.Email)
        coEvery { repository.identify(IDENTIFIER) } returns Result.Success(CHALLENGE)
        coEvery { repository.sendCode(CHALLENGE, null) } returns Result.Success(Unit)
        coEvery { repository.verify(CODE) } returns
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate()))
        coEvery { repository.createAccount() } returns Result.Success(credentials)
        viewModel = SignupViewModel(repository, timeSource = VirtualTimeSource(testDispatcher.scheduler))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        clearAllMocks()
    }

    @Test
    fun `initialization - nothing has run`() = runTest {
        assertThat(viewModel.state.value).isEqualTo(SignupState.Idle)
        coVerify(exactly = 0) { repository.open() }
    }

    @Test
    fun `start - opens the sign-up and asks for the email`() = runTest {
        viewModel.send(SignupIntent.Start)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(emailForm())
    }

    @Test
    fun `start - twice - opens once`() = runTest {
        viewModel.send(SignupIntent.Start)
        viewModel.send(SignupIntent.Start)
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.open() }
    }

    // region the set-up of a second factor

    @Test
    fun `a new account the tenant asks to set up a factor - hands the session to MFA, and the sign-up waits`() = runTest {
        asksForPhoneSetUp()
        val effects = collectEffects()

        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        val engine = viewModel.mfa.value
        assertThat(engine?.state?.value).isEqualTo(MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone)))
        assertThat(effects).isEmpty()
    }

    @Test
    fun `the set-up - a phone, its code, the recovery code saved - signs in, once, as a new account`() = runTest {
        val setUpCredentials = mockk<Credentials>()
        coEvery { mfaRepository.enrollPhone(NUMBER) } returns Result.Success(EnrollmentSent.Sent(MASKED))
        coEvery { mfaRepository.verifyCode(any(), CODE) } returns Result.Success(CodeStatus.RecoveryCodeNext)
        coEvery { mfaRepository.enrollRecoveryCode() } returns Result.Success("ABCD-EFGH")
        coEvery { mfaRepository.confirmRecoveryCode() } returns Result.Success(CodeStatus.Verified(setUpCredentials))
        asksForPhoneSetUp()
        val effects = collectEffects()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        val engine = viewModel.mfa.value!!

        engine.onIntent(MfaIntent.SelectEnrollment(EnrollmentOption.Phone))
        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, null))
        runCurrent()
        engine.onIntent(MfaIntent.SubmitCode(CODE))
        runCurrent()
        val phone = MfaFactor.EnrolledPhone(NUMBER, null, MASKED)
        assertThat(engine.state.value)
            .isEqualTo(MfaState.SaveRecoveryCode(MfaRound(1, listOf(phone)), "ABCD-EFGH", isSetUp = true))
        assertThat(effects).isEmpty()

        engine.onIntent(MfaIntent.ConfirmRecoveryCode)
        runCurrent()

        // The sheet is gone and the sign-up goes on as for any new account: its success screen, then the app.
        assertThat(effects).containsExactly(SignupEffect.AccountCreated(setUpCredentials))
        assertThat(viewModel.state.value).isEqualTo(SignupState.Authenticated)
        assertThat(viewModel.mfa.value).isNull()
        coVerify(exactly = 1) { repository.createAccount() }
    }

    @Test
    fun `an account that exists with no second factor - sets one up after its code, and is signed in, not created`() =
        runTest {
            val setUpCredentials = mockk<Credentials>()
            coEvery { repository.verify(CODE) } returns
                failure(SignupError.SetUpRequired(listOf(EnrollmentOption.Phone)))
            every { repository.mfaRepository() } returns mfaRepository
            coEvery { mfaRepository.enrollPhone(NUMBER) } returns Result.Success(EnrollmentSent.Sent(MASKED))
            coEvery { mfaRepository.verifyCode(any(), CODE) } returns Result.Success(CodeStatus.Verified(setUpCredentials))
            val effects = collectEffects()
            startAtCode()
            viewModel.send(SignupIntent.SubmitCode(CODE))
            advanceUntilIdle()
            val engine = viewModel.mfa.value!!

            engine.onIntent(MfaIntent.SelectEnrollment(EnrollmentOption.Phone))
            engine.onIntent(MfaIntent.SubmitNumber(NUMBER, null))
            runCurrent()
            engine.onIntent(MfaIntent.SubmitCode(CODE))
            runCurrent()

            assertThat(effects).containsExactly(SignupEffect.SignedIn(setUpCredentials))
            assertThat(viewModel.state.value).isEqualTo(SignupState.Authenticated)
            assertThat(viewModel.mfa.value).isNull()
            coVerify(exactly = 0) { repository.createAccount() }
        }

    @Test
    fun `leaving the set-up - the account exists, so the sign-up exits and the set-up is over`() = runTest {
        asksForPhoneSetUp()
        val effects = collectEffects()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        val engine = viewModel.mfa.value!!

        viewModel.leaveSetUp()

        // Kept, so the step on show stays drawn while the screen leaves, instead of the sign-up form behind it.
        assertThat(effects).containsExactly(SignupEffect.Exit)
        assertThat(viewModel.mfa.value).isSameInstanceAs(engine)
        assertThat(engine.isRunning).isFalse()
    }

    @Test
    fun `Back during the set-up - goes to MFA, and out of the sign-up from its first list`() = runTest {
        asksForPhoneSetUp()
        val effects = collectEffects()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        viewModel.onSetUpBack()
        runCurrent()

        // The list is the first step, so Back there leaves the set-up, and with it the sign-up. A second Back adds nothing.
        assertThat(effects).containsExactly(SignupEffect.Exit)
        viewModel.onSetUpBack()
        runCurrent()
        assertThat(effects).containsExactly(SignupEffect.Exit)
        assertThat(viewModel.mfa.value).isNotNull()
    }

    @Test
    fun `Cancel in the set-up - from a screen of the app's own - leaves the sign-up like Back from the first list`() = runTest {
        asksForPhoneSetUp()
        val effects = collectEffects()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        val engine = viewModel.mfa.value!!

        engine.onIntent(MfaIntent.Cancel)
        runCurrent()

        assertThat(effects).containsExactly(SignupEffect.Exit)
        assertThat(engine.isRunning).isFalse()
        assertThat(viewModel.state.value).isNotEqualTo(SignupState.Authenticated)
    }

    @Test
    fun `a set-up that fails - keeps its error screen, signs nobody in, and Back from it leaves the sign-up`() = runTest {
        val tooMany = MfaError.TooManyAuthenticators()
        coEvery { mfaRepository.enrollPhone(NUMBER) } returns Result.Error(tooMany)
        asksForPhoneSetUp()
        val effects = collectEffects()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        val engine = viewModel.mfa.value!!

        engine.onIntent(MfaIntent.SelectEnrollment(EnrollmentOption.Phone))
        engine.onIntent(MfaIntent.SubmitNumber(NUMBER, null))
        runCurrent()

        // Its error screen stays on show, the engine is over, and the sign-up has been told nothing.
        assertThat(engine.state.value).isEqualTo(MfaState.Failed(tooMany))
        assertThat(effects).isEmpty()
        assertThat(viewModel.mfa.value).isSameInstanceAs(engine)

        viewModel.onSetUpBack()

        assertThat(effects).containsExactly(SignupEffect.Exit)
    }

    @Test
    fun `a lost connection asking for the recovery code - keeps the set-up, and Try again goes on to sign in as a new account`() =
        runTest {
            val setUpCredentials = mockk<Credentials>()
            coEvery { mfaRepository.enrollPhone(NUMBER) } returns Result.Success(EnrollmentSent.Sent(MASKED))
            coEvery { mfaRepository.verifyCode(any(), CODE) } returns Result.Success(CodeStatus.RecoveryCodeNext)
            coEvery { mfaRepository.enrollRecoveryCode() } returnsMany
                listOf(Result.Error(MfaError.Network()), Result.Success("ABCD-EFGH"))
            coEvery { mfaRepository.confirmRecoveryCode() } returns Result.Success(CodeStatus.Verified(setUpCredentials))
            asksForPhoneSetUp()
            val effects = collectEffects()
            startAtCode()
            viewModel.send(SignupIntent.SubmitCode(CODE))
            advanceUntilIdle()
            val engine = viewModel.mfa.value!!
            engine.onIntent(MfaIntent.SelectEnrollment(EnrollmentOption.Phone))
            engine.onIntent(MfaIntent.SubmitNumber(NUMBER, null))
            runCurrent()
            engine.onIntent(MfaIntent.SubmitCode(CODE))
            runCurrent()

            // The sheet stays, with the set-up still running; going back is held until the code has come.
            assertThat(engine.state.value).isInstanceOf(MfaState.RecoveryCodeMissing::class.java)
            assertThat(effects).isEmpty()
            viewModel.onSetUpBack()
            assertThat(effects).isEmpty()

            engine.onIntent(MfaIntent.RetryRecoveryCode)
            runCurrent()
            engine.onIntent(MfaIntent.ConfirmRecoveryCode)
            runCurrent()

            assertThat(effects).containsExactly(SignupEffect.AccountCreated(setUpCredentials))
            assertThat(viewModel.mfa.value).isNull()
        }

    @Test
    fun `a set-up that was left - ends for good when the sign-up is left, and the next one may exit again`() = runTest {
        asksForPhoneSetUp()
        val effects = collectEffects()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        viewModel.leaveSetUp()

        viewModel.send(SignupIntent.Leave)

        assertThat(viewModel.mfa.value).isNull()
        assertThat(effects).containsExactly(SignupEffect.Exit)
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        viewModel.leaveSetUp()
        assertThat(effects).containsExactly(SignupEffect.Exit, SignupEffect.Exit)
    }

    @Test
    fun `a password sign-up that goes on to a set-up - drops the typed password as the account is made`() = runTest {
        coEvery { repository.verify(CODE) } returns
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy())))
        coEvery { repository.createAccount(PASSWORD) } returns
            failure(SignupError.SetUpRequired(listOf(EnrollmentOption.Phone)))
        every { repository.mfaRepository() } returns mfaRepository
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        viewModel.onPasswordTyped(PASSWORD)
        assertThat(viewModel.typedPassword).isEqualTo(PASSWORD)

        viewModel.send(SignupIntent.SubmitPassword(PASSWORD))
        advanceUntilIdle()

        assertThat(viewModel.mfa.value).isNotNull()
        assertThat(viewModel.typedPassword).isEmpty()
    }

    @Test
    fun `leaving the sign-up - ends a set-up that is running`() = runTest {
        asksForPhoneSetUp()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        val engine = viewModel.mfa.value!!

        viewModel.send(SignupIntent.Leave)

        assertThat(viewModel.mfa.value).isNull()
        assertThat(engine.isRunning).isFalse()
    }

    // endregion

    @Test
    fun `a new account - email, code, then the account - signs in once, with the credentials`() = runTest {
        val effects = collectEffects()

        startAtEntry()
        viewModel.send(SignupIntent.SubmitForm(listOf(IDENTIFIER)))
        advanceUntilIdle()
        assertThat(viewModel.state.value).isInstanceOf(SignupState.Code::class.java)
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(SignupState.Authenticated)
        assertThat(effects).containsExactly(SignupEffect.AccountCreated(credentials))
        coVerify(exactly = 1) { repository.createAccount() }
    }

    @Test
    fun `an email that already has an account - the code signs that user in, with no account created`() = runTest {
        coEvery { repository.verify(CODE) } returns Result.Success(SignupProgress.SignedIn(credentials))
        val effects = collectEffects()

        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        assertThat(effects).containsExactly(SignupEffect.SignedIn(credentials))
        coVerify(exactly = 0) { repository.createAccount() }
    }

    @Test
    fun `an email the server refuses - stays on the entry with the message, and sends no code`() = runTest {
        coEvery { repository.identify(IDENTIFIER) } returns failure(SignupError.InvalidEmail)

        startAtEntry()
        viewModel.send(SignupIntent.SubmitForm(listOf(IDENTIFIER)))
        advanceUntilIdle()

        assertThat(viewModel.state.value)
            .isEqualTo(emailForm(ADDRESS, error = SignupError.InvalidEmail))
        coVerify(exactly = 0) { repository.sendCode(any(), any()) }
    }

    @Test
    fun `a wrong code - stays on the code screen with the message`() = runTest {
        coEvery { repository.verify(CODE) } returns failure(SignupError.InvalidCode)

        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        val code = viewModel.state.value as SignupState.Code
        assertThat(code.error).isEqualTo(SignupError.InvalidCode)
        assertThat(code.phase).isEqualTo(CodePhase.Ready)
    }

    @Test
    fun `the connection drops while the account is created - try again creates it without the code`() = runTest {
        coEvery { repository.createAccount() } returnsMany listOf(
            failure(SignupError.Network),
            Result.Success(credentials),
        )
        val effects = collectEffects()

        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        val failed = viewModel.state.value as SignupState.Failed
        assertThat(failed.retry).isInstanceOf(SignupRetry.CreateAccount::class.java)
        viewModel.send(SignupIntent.Retry)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(SignupState.Authenticated)
        assertThat(effects).containsExactly(SignupEffect.AccountCreated(credentials))
        coVerify(exactly = 1) { repository.verify(CODE) }
        coVerify(exactly = 2) { repository.createAccount() }
    }

    @Test
    fun `no sign-up offered - says it is unavailable`() = runTest {
        coEvery { repository.open() } returns failure(SignupError.Unavailable)

        viewModel.send(SignupIntent.Start)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(SignupState.Unavailable)
    }

    @Test
    fun `try again after the sign-up opens badly - opens a new one`() = runTest {
        coEvery { repository.open() } returnsMany listOf(
            failure(SignupError.Network),
            opened(SignupKind.Email),
        )

        viewModel.send(SignupIntent.Start)
        advanceUntilIdle()
        viewModel.send(SignupIntent.Retry)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(emailForm())
        coVerify(exactly = 2) { repository.open() }
    }

    @Test
    fun `back from the code screen - returns to the entry with the email, sending nothing`() = runTest {
        startAtCode()

        viewModel.send(SignupIntent.Back)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(emailForm(ADDRESS))
        coVerify(exactly = 1) { repository.sendCode(CHALLENGE, null) }
    }

    @Test
    fun `back from the entry - tells the host to leave, once`() = runTest {
        val effects = collectEffects()
        startAtEntry()

        viewModel.send(SignupIntent.Back)
        advanceUntilIdle()

        assertThat(effects).containsExactly(SignupEffect.Exit)
    }

    @Test
    fun `leave then start - opens a new sign-up`() = runTest {
        startAtCode()

        viewModel.send(SignupIntent.Leave)
        assertThat(viewModel.state.value).isEqualTo(SignupState.Idle)
        viewModel.send(SignupIntent.Start)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(emailForm())
        coVerify(exactly = 2) { repository.open() }
    }

    @Test
    fun `leave while a call is on its way - its answer is not heard`() = runTest {
        val answer = CompletableDeferred<Result<SignupOpened, SignupFailure>>()
        coEvery { repository.open() } coAnswers { answer.await() }
        viewModel.send(SignupIntent.Start)
        runCurrent()

        viewModel.send(SignupIntent.Leave)
        answer.complete(opened(SignupKind.Email))
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(SignupState.Idle)
    }

    @Test
    fun `the wait before another code - counts down, then opens resend, which sends the code again`() = runTest {
        startAtCode(untilIdle = false)

        viewModel.send(SignupIntent.Resend)
        runCurrent()
        assertThat((viewModel.state.value as SignupState.Code).phase).isEqualTo(CodePhase.Ready)
        advanceTimeBy(RESEND_WAIT_SECONDS * 1_000L)
        runCurrent()
        assertThat((viewModel.state.value as SignupState.Code).resendSecondsLeft).isEqualTo(0)
        viewModel.send(SignupIntent.Resend)
        runCurrent()

        coVerify(exactly = 2) { repository.sendCode(CHALLENGE, null) }
        assertThat((viewModel.state.value as SignupState.Code).resendSecondsLeft).isEqualTo(RESEND_WAIT_SECONDS)
    }

    @Test
    fun `the wait - the device sleeps through it - is made up for on the next tick`() = runTest {
        val clock = VirtualTimeSource(testDispatcher.scheduler)
        viewModel = SignupViewModel(repository, timeSource = clock)
        startAtCode()

        clock.sleep((RESEND_WAIT_SECONDS + 5) * 1_000L)
        advanceTimeBy(1_000L)
        runCurrent()

        assertThat((viewModel.state.value as SignupState.Code).resendSecondsLeft).isEqualTo(0)
    }

    @Test
    fun `a phone that takes a text and a call - asks how, then sends the code the way chosen`() = runTest {
        coEvery { repository.open() } returns opened(SignupKind.Phone)
        coEvery { repository.identify(PHONE) } returns Result.Success(BOTH_WAYS)
        coEvery { repository.sendCode(BOTH_WAYS, PhoneDeliveryMethod.VOICE) } returns Result.Success(Unit)
        startAtEntry()

        viewModel.send(SignupIntent.SubmitForm(listOf(PHONE)))
        advanceUntilIdle()
        assertThat(viewModel.state.value).isEqualTo(SignupState.Delivery(PHONE, BOTH_WAYS, phoneDraft))
        coVerify(exactly = 0) { repository.sendCode(any(), any()) }

        viewModel.send(SignupIntent.ChooseDelivery(PhoneDeliveryMethod.VOICE))
        runCurrent()

        assertThat(viewModel.state.value)
            .isEqualTo(SignupState.Code(PHONE, BOTH_WAYS, PhoneDeliveryMethod.VOICE, phoneDraft))
        coVerify(exactly = 1) { repository.sendCode(BOTH_WAYS, PhoneDeliveryMethod.VOICE) }
    }

    @Test
    fun `a phone's expired code - stays, and resend starts the sign-up over for the same number`() = runTest {
        val fresh = SignupChallenge(index = 9, sentTo = BOTH_WAYS.sentTo, deliveries = BOTH_WAYS.deliveries)
        coEvery { repository.open() } returns opened(SignupKind.Phone)
        coEvery { repository.identify(PHONE) } returns
            Result.Success(SignupChallenge(1, deliveries = listOf(PhoneDeliveryMethod.TEXT)))
        coEvery { repository.sendCode(any(), PhoneDeliveryMethod.TEXT) } returns Result.Success(Unit)
        coEvery { repository.verify(CODE) } returns failure(SignupError.CodeExpired)
        coEvery { repository.replaceExpiredCode(PHONE, PhoneDeliveryMethod.TEXT) } returns Result.Success(fresh)
        startAtEntry()
        viewModel.send(SignupIntent.SubmitForm(listOf(PHONE)))
        advanceUntilIdle()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        val expired = viewModel.state.value as SignupState.Code
        assertThat(expired.isExpired).isTrue()
        assertThat(expired.resendSecondsLeft).isEqualTo(0)

        viewModel.send(SignupIntent.Resend)
        runCurrent()

        val renewed = viewModel.state.value as SignupState.Code
        assertThat(renewed.challenge).isEqualTo(fresh)
        assertThat(renewed.isExpired).isFalse()
        assertThat(renewed.resendSecondsLeft).isEqualTo(RESEND_WAIT_SECONDS)
        coVerify(exactly = 1) { repository.replaceExpiredCode(PHONE, PhoneDeliveryMethod.TEXT) }
    }

    @Test
    fun `two identifiers - each code in turn - the second is sent by itself, then the account is created`() =
        runTest {
            twoRequired()
            val effects = collectEffects()

            startAtEmailCode()
            viewModel.send(SignupIntent.SubmitCode(CODE))
            advanceUntilIdle()

            val phoneCode = viewModel.state.value as SignupState.Code
            assertThat(phoneCode.identifier).isEqualTo(PHONE)
            assertThat(phoneCode.challenge).isEqualTo(PHONE_CHALLENGE)
            assertThat(phoneCode.draft.verified).containsExactly(SignupKind.Email)
            coVerify(exactly = 0) { repository.createAccount() }

            viewModel.send(SignupIntent.SubmitCode(CODE))
            advanceUntilIdle()

            assertThat(effects).containsExactly(
                SignupEffect.Verified(SignupKind.Email),
                SignupEffect.AccountCreated(credentials),
            ).inOrder()
            coVerify(exactly = 1) { repository.identify(IDENTIFIER) }
            coVerify(exactly = 1) { repository.identify(PHONE) }
            coVerify(exactly = 1) { repository.createAccount() }
        }

    @Test
    fun `two identifiers - the connection drops sending the second - try again sends it, not the first`() = runTest {
        twoRequired()
        coEvery { repository.identify(PHONE) } returnsMany listOf<Result<SignupChallenge, SignupFailure>>(
            failure(SignupError.Network),
            Result.Success(PHONE_CHALLENGE),
        )

        startAtEmailCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        val failed = viewModel.state.value as SignupState.Failed
        assertThat(failed.retry).isInstanceOf(SignupRetry.ContinueAfterVerified::class.java)

        viewModel.send(SignupIntent.Retry)
        advanceUntilIdle()

        assertThat((viewModel.state.value as SignupState.Code).identifier).isEqualTo(PHONE)
        coVerify(exactly = 1) { repository.identify(IDENTIFIER) }
        coVerify(exactly = 2) { repository.identify(PHONE) }
    }

    /** An email and a phone, both required: the email's code is checked first, and the phone's second. */
    @Test
    fun `a password sign-up - the typed password goes with the account, then is dropped`() = runTest {
        coEvery { repository.verify(CODE) } returns
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy())))
        coEvery { repository.createAccount(PASSWORD) } returns Result.Success(credentials)
        val effects = collectEffects()
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        assertThat(viewModel.state.value).isInstanceOf(SignupState.Password::class.java)

        viewModel.onPasswordTyped(PASSWORD)
        viewModel.send(SignupIntent.SubmitPassword(PASSWORD))
        assertThat(viewModel.typedPassword).isEqualTo(PASSWORD)
        advanceUntilIdle()

        assertThat(effects).containsExactly(
            SignupEffect.Verified(SignupKind.Email),
            SignupEffect.AccountCreated(credentials),
        ).inOrder()
        assertThat(viewModel.typedPassword).isEmpty()
        coVerify(exactly = 1) { repository.createAccount(PASSWORD) }
    }

    @Test
    fun `a password sign-up - the password checked is the one sent, even when the field was never written`() = runTest {
        coEvery { repository.verify(CODE) } returns
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy())))
        coEvery { repository.createAccount(PASSWORD) } returns Result.Success(credentials)
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        viewModel.send(SignupIntent.SubmitPassword(PASSWORD))
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.createAccount(PASSWORD) }
        assertThat(viewModel.state.value).isEqualTo(SignupState.Authenticated)
    }

    @Test
    fun `a password sign-up - refused, the password stays, and leaving drops it`() = runTest {
        coEvery { repository.verify(CODE) } returns
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy())))
        coEvery { repository.createAccount(PASSWORD) } returns failure(SignupError.InvalidPassword)
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()

        viewModel.onPasswordTyped(PASSWORD)
        viewModel.send(SignupIntent.SubmitPassword(PASSWORD))
        advanceUntilIdle()
        assertThat((viewModel.state.value as SignupState.Password).error).isEqualTo(SignupError.InvalidPassword)
        assertThat(viewModel.typedPassword).isEqualTo(PASSWORD)

        viewModel.send(SignupIntent.Leave)

        assertThat(viewModel.typedPassword).isEmpty()
    }

    @Test
    fun `a password sign-up - a lost connection, then Try again sends the same password again`() = runTest {
        coEvery { repository.verify(CODE) } returns
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy())))
        coEvery { repository.createAccount(PASSWORD) } returnsMany
            listOf(failure(SignupError.Network), Result.Success(credentials))
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        viewModel.onPasswordTyped(PASSWORD)
        viewModel.send(SignupIntent.SubmitPassword(PASSWORD))
        advanceUntilIdle()
        assertThat(viewModel.state.value).isInstanceOf(SignupState.Failed::class.java)
        assertThat(viewModel.typedPassword).isEqualTo(PASSWORD)

        viewModel.send(SignupIntent.Retry)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(SignupState.Authenticated)
        coVerify(exactly = 2) { repository.createAccount(PASSWORD) }
        assertThat(viewModel.typedPassword).isEmpty()
    }

    // region a passkey

    @Test
    fun `a passkey sign-up - the sheet is asked for with the offer, and the passkey it returns creates the account`() =
        runTest {
            coEvery { repository.verify(CODE) } returns offered()
            coEvery { repository.createAccountWithPasskey(REGISTRATION) } returns Result.Success(credentials)
            val effects = collectEffects()
            startAtPasskey()

            viewModel.send(SignupIntent.CreatePasskey)
            assertThat(effects.last()).isEqualTo(SignupEffect.ShowPasskeySheet(OFFER.requestJson))
            coVerify(exactly = 0) { repository.createAccountWithPasskey(any()) }
            viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
            advanceUntilIdle()

            assertThat(viewModel.state.value).isEqualTo(SignupState.Authenticated)
            assertThat(effects.last()).isEqualTo(SignupEffect.AccountCreated(credentials))
            coVerify(exactly = 1) { repository.createAccountWithPasskey(REGISTRATION) }
            coVerify(exactly = 0) { repository.createAccount(any()) }
        }

    @Test
    fun `a passkey sign-up - a refused passkey comes back with the server's new offer, to answer again`() = runTest {
        coEvery { repository.verify(CODE) } returns offered()
        coEvery { repository.createAccountWithPasskey(REGISTRATION) } returns
            failure(SignupError.PasskeyRejected(NEW_OFFER))
        val effects = collectEffects()
        startAtPasskey()

        viewModel.send(SignupIntent.CreatePasskey)
        viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        advanceUntilIdle()

        val screen = viewModel.state.value as SignupState.Passkey
        assertThat(screen.error).isEqualTo(SignupError.PasskeyNotCreated)
        assertThat(screen.offer).isEqualTo(NEW_OFFER)
        viewModel.send(SignupIntent.CreatePasskey)
        assertThat(effects.last()).isEqualTo(SignupEffect.ShowPasskeySheet(NEW_OFFER.requestJson))
    }

    @Test
    fun `a passkey sign-up - Continue without a passkey creates the account with no password`() = runTest {
        coEvery { repository.verify(CODE) } returns offered()
        val effects = collectEffects()
        startAtPasskey()

        viewModel.send(SignupIntent.ContinueWithoutPasskey)
        advanceUntilIdle()

        assertThat(effects.last()).isEqualTo(SignupEffect.AccountCreated(credentials))
        coVerify(exactly = 1) { repository.createAccount(null) }
        coVerify(exactly = 0) { repository.createAccountWithPasskey(any()) }
    }

    @Test
    fun `a passkey sign-up - left while the passkey is on its way, the answer is not heard`() = runTest {
        coEvery { repository.verify(CODE) } returns offered()
        coEvery { repository.createAccountWithPasskey(REGISTRATION) } coAnswers {
            CompletableDeferred<Unit>().await()
            Result.Success(credentials)
        }
        val effects = collectEffects()
        startAtPasskey()
        viewModel.send(SignupIntent.CreatePasskey)
        viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        runCurrent()

        viewModel.send(SignupIntent.Leave)
        advanceUntilIdle()

        assertThat(viewModel.state.value).isEqualTo(SignupState.Idle)
        assertThat(effects.filterIsInstance<SignupEffect.AccountCreated>()).isEmpty()
    }

    private fun offered(offer: SignupPasskeyOffer = OFFER) =
        Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate(passkey = offer)))

    /** The email's code verified, and the server offers a passkey for the account. */
    private suspend fun kotlinx.coroutines.test.TestScope.startAtPasskey() {
        startAtCode()
        viewModel.send(SignupIntent.SubmitCode(CODE))
        advanceUntilIdle()
        assertThat(viewModel.state.value).isInstanceOf(SignupState.Passkey::class.java)
    }

    // endregion

    private fun twoRequired() {
        val roles = SignupRoles(listOf(SignupKind.Email, SignupKind.Phone))
        coEvery { repository.open() } returns Result.Success(SignupOpened(roles, SignupNext.AskFor(roles.all)))
        coEvery { repository.identify(PHONE) } returns Result.Success(PHONE_CHALLENGE)
        coEvery { repository.sendCode(PHONE_CHALLENGE, PhoneDeliveryMethod.TEXT) } returns Result.Success(Unit)
        coEvery { repository.verify(CODE) } returnsMany listOf(
            Result.Success(SignupProgress.Continue(SignupNext.AskFor(listOf(SignupKind.Phone)))),
            Result.Success(SignupProgress.Continue(SignupNext.ReadyToCreate())),
        )
    }

    /** The form is filled with both identifiers, and the email's code is on screen. */
    private suspend fun kotlinx.coroutines.test.TestScope.startAtEmailCode() {
        startAtEntry()
        viewModel.send(SignupIntent.SubmitForm(listOf(IDENTIFIER, PHONE)))
        advanceUntilIdle()
        assertThat((viewModel.state.value as SignupState.Code).identifier).isEqualTo(IDENTIFIER)
    }

    private fun opened(kind: SignupKind) =
        Result.Success(SignupOpened(SignupRoles(listOf(kind)), SignupNext.AskFor(listOf(kind))))

    private fun emailForm(value: String = "", error: SignupError.Fixable? = null) = SignupState.Form(
        SignupDraft(
            SignupRoles(listOf(SignupKind.Email)),
            SignupNext.AskFor(listOf(SignupKind.Email)),
            typed = listOfNotNull(SignupIdentifier(SignupKind.Email, value).takeIf { value.isNotEmpty() }),
        ),
        entryKind = SignupKind.Email,
        error = error?.let { SignupFieldError(SignupKind.Email, it) },
    )

    private val phoneDraft = SignupDraft(
        SignupRoles(listOf(SignupKind.Phone)),
        SignupNext.AskFor(listOf(SignupKind.Phone)),
        typed = listOf(PHONE),
    )

    private suspend fun kotlinx.coroutines.test.TestScope.startAtEntry() {
        viewModel.send(SignupIntent.Start)
        advanceUntilIdle()
    }

    /** [untilIdle] false stops right after the code is out, with the wait still counting. */
    private suspend fun kotlinx.coroutines.test.TestScope.startAtCode(untilIdle: Boolean = true) {
        startAtEntry()
        viewModel.send(SignupIntent.SubmitForm(listOf(IDENTIFIER)))
        if (untilIdle) advanceUntilIdle() else runCurrent()
    }

    /** Collects what the host would be told, from now on. */
    private fun kotlinx.coroutines.test.TestScope.collectEffects(): MutableList<SignupEffect> {
        val effects = mutableListOf<SignupEffect>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(effects) }
        return effects
    }

    /** The tenant asks the new account for a phone to be set up, which MFA runs on this session. */
    private fun asksForPhoneSetUp() {
        coEvery { repository.createAccount() } returns failure(SignupError.SetUpRequired(listOf(EnrollmentOption.Phone)))
        every { repository.mfaRepository() } returns mfaRepository
    }

    private fun failure(error: SignupError) = Result.Error(SignupFailure(error))

    private companion object {
        const val ADDRESS = "jane@example.com"
        const val CODE = "123456"
        const val NUMBER = "+14155550123"
        const val MASKED = "+1415*****23"
        const val PASSWORD = "sunrise42"
        const val REGISTRATION = """{"id":"credential"}"""
        val OFFER = SignupPasskeyOffer("""{"challenge":"first"}""")
        val NEW_OFFER = SignupPasskeyOffer("""{"challenge":"second"}""")
        val IDENTIFIER = SignupIdentifier(SignupKind.Email, ADDRESS)
        val CHALLENGE = SignupChallenge(index = 1)
        val PHONE = SignupIdentifier(SignupKind.Phone, "+15551234567")
        val PHONE_CHALLENGE = SignupChallenge(
            index = 2,
            sentTo = "+1XXXXXX4567",
            deliveries = listOf(PhoneDeliveryMethod.TEXT),
        )
        val BOTH_WAYS = SignupChallenge(
            index = 1,
            sentTo = "+1XXXXXX4567",
            deliveries = listOf(PhoneDeliveryMethod.TEXT, PhoneDeliveryMethod.VOICE),
        )
    }
}

/** A clock that follows the test's virtual time, and can be pushed ahead to stand for a device that slept. */
@OptIn(ExperimentalCoroutinesApi::class)
private class VirtualTimeSource(private val scheduler: TestCoroutineScheduler) : TimeSource {

    private var sleptMillis = 0L

    fun sleep(millis: Long) {
        sleptMillis += millis
    }

    private fun nowMillis() = scheduler.currentTime + sleptMillis

    override fun markNow(): TimeMark = VirtualMark(nowMillis())

    private inner class VirtualMark(private val startedAtMillis: Long) : TimeMark {
        override fun elapsedNow(): Duration = (nowMillis() - startedAtMillis).milliseconds
    }
}
