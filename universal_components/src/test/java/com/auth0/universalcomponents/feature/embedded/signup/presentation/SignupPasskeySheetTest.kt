package com.auth0.universalcomponents.feature.embedded.signup.presentation

import android.app.Activity
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import com.auth0.universalcomponents.utils.PasskeyCreation
import com.auth0.universalcomponents.utils.createCredential
import com.auth0.universalcomponents.utils.passkeyCreationRequest
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * The screen shows the passkey sheet with the Activity it has, and always tells the sign-up how it ended, so a sign-up
 * never waits for an answer that can't come.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SignupPasskeySheetTest {

    private val viewModel = mockk<SignupViewModel>(relaxed = true)
    private val activity = mockk<Activity>()
    private val request = mockk<CreatePublicKeyCredentialRequest>()

    // The library builds its request from the offer with Android's JSON classes, which a unit test doesn't have, so
    // building the request and `createCredential`, which shows the sheet, are stood in for.
    @Before
    fun setup() {
        mockkStatic(CREDENTIAL_UTIL)
        every { passkeyCreationRequest(any()) } returns request
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `the sheet returns a passkey - the sign-up is told, with the answer for the server`() = runTest {
        coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } returns ANSWER

        viewModel.showPasskeySheet(activity, OFFER)

        verify(exactly = 1) { viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(ANSWER))) }
    }

    @Test
    fun `the sheet is shown for the server's offer`() = runTest {
        coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } returns ANSWER

        viewModel.showPasskeySheet(activity, OFFER)

        verify(exactly = 1) { passkeyCreationRequest(OFFER) }
        coVerify(exactly = 1) { createCredential(activity, request) }
    }

    @Test
    fun `the sheet fails - the sign-up is told it was not created, so Try again can show it again`() = runTest {
        val thrown = CreateCredentialUnknownException("interrupted")
        coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } throws thrown

        viewModel.showPasskeySheet(activity, OFFER)

        verify(exactly = 1) { viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.NotCreated(thrown))) }
    }

    @Test
    fun `no credential provider on the device - the sign-up is told nothing can be created`() = runTest {
        val thrown = CreateCredentialProviderConfigurationException("no provider")
        coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } throws thrown

        viewModel.showPasskeySheet(activity, OFFER)

        verify(exactly = 1) { viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.Unavailable(thrown))) }
    }

    @Test
    fun `the screen goes away with the sheet open - the request is cancelled and the sign-up is told it was cancelled`() =
        runTest {
            coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } coAnswers { awaitCancellation() }
            val sheet = launch { viewModel.showPasskeySheet(activity, OFFER) }
            advanceUntilIdle()

            sheet.cancel()
            advanceUntilIdle()

            verify(exactly = 1) { viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.Cancelled)) }
        }

    @Test
    fun `the screen is already gone when the sheet would show - the sign-up is still told, so it is not left waiting`() =
        runTest {
            coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } coAnswers { awaitCancellation() }
            val gone = Job().apply { cancel() }

            launch(gone, start = CoroutineStart.UNDISPATCHED) { viewModel.showPasskeySheet(activity, OFFER) }

            verify(exactly = 1) { viewModel.send(SignupIntent.PasskeyAnswered(PasskeyCreation.Cancelled)) }
        }

    @Test
    fun `no Activity to show it with - the sign-up is told it was not created, and no sheet is asked for`() = runTest {
        val sent = slot<SignupIntent>()
        every { viewModel.send(capture(sent)) } returns Unit

        viewModel.showPasskeySheet(null, OFFER)

        val answer = (sent.captured as SignupIntent.PasskeyAnswered).creation
        assertThat(answer).isInstanceOf(PasskeyCreation.NotCreated::class.java)
        coVerify(exactly = 0) { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) }
    }

    private companion object {
        const val OFFER = """{"challenge":"first"}"""
        const val ANSWER = """{"id":"credential"}"""
        const val CREDENTIAL_UTIL = "com.auth0.universalcomponents.utils.CredentialManagerUtilKt"
    }
}
