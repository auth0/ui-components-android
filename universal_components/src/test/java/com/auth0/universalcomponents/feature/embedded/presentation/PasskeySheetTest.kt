package com.auth0.universalcomponents.feature.embedded.presentation

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PublicKeyCredential
import com.auth0.universalcomponents.Auth0UniversalComponents
import com.auth0.universalcomponents.PasskeyConfiguration
import com.auth0.universalcomponents.utils.PasskeySignIn
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * The screen shows the passkey sheet with the Activity it has, and always tells the sign-in how it ended, so a sign-in
 * never waits for an answer that can't come.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasskeySheetTest {

    private val viewModel = mockk<LoginFlowViewModel>(relaxed = true)
    private val manager = mockk<CredentialManager>()
    private val activity = mockk<Activity>()

    @Before
    fun setup() {
        mockkObject(Auth0UniversalComponents)
        every { Auth0UniversalComponents.passkeyConfiguration } returns PasskeyConfiguration(manager)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `the sheet ends - the sign-in is told how`() = runTest {
        val passkey = mockk<PublicKeyCredential> { every { authenticationResponseJson } returns ANSWER }
        coEvery { manager.getCredential(any<android.content.Context>(), any<GetCredentialRequest>()) } returns
            GetCredentialResponse(passkey)

        viewModel.showPasskeySheet(activity, "{}")

        verify(exactly = 1) { viewModel.send(LoginIntent.PasskeyAnswered(PasskeySignIn.Signed(ANSWER))) }
    }

    @Test
    fun `the screen goes away with the sheet open - the request is cancelled and the sign-in is told it closed`() =
        runTest {
            coEvery { manager.getCredential(any<android.content.Context>(), any<GetCredentialRequest>()) } coAnswers {
                awaitCancellation()
            }
            val sheet = launch { viewModel.showPasskeySheet(activity, "{}") }
            advanceUntilIdle()

            sheet.cancel()
            advanceUntilIdle()

            verify(exactly = 1) { viewModel.send(LoginIntent.PasskeyAnswered(PasskeySignIn.Cancelled)) }
        }

    @Test
    fun `no Activity to show it with - the sign-in is told the sheet failed, and the manager is never asked`() =
        runTest {
            val sent = slot<LoginIntent>()
            every { viewModel.send(capture(sent)) } returns Unit

            viewModel.showPasskeySheet(null, "{}")

            val answer = (sent.captured as LoginIntent.PasskeyAnswered).answer
            assertThat(answer).isInstanceOf(PasskeySignIn.Failed::class.java)
            coVerify(exactly = 0) { manager.getCredential(any<android.content.Context>(), any<GetCredentialRequest>()) }
        }

    private companion object {
        const val ANSWER = """{"id":"credential"}"""
    }
}
