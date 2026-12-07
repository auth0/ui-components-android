package com.auth0.universalcomponents.utils

import android.content.Context
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.domerrors.AbortError
import androidx.credentials.exceptions.domerrors.NotAllowedError
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import com.auth0.universalcomponents.Auth0UniversalComponents
import com.auth0.universalcomponents.PasskeyConfiguration
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.coroutines.cancellation.CancellationException

/**
 * The system passkey sheet runs in a ViewModel's scope, so whatever it throws must come back as a result, and each
 * thing it throws must mean the right thing to the user.
 */
class CredentialManagerUtilTest {

    private val manager = mockk<CredentialManager>()
    private val context = mockk<Context>()

    @Before
    fun setup() {
        mockkObject(Auth0UniversalComponents)
        every { Auth0UniversalComponents.passkeyConfiguration } returns PasskeyConfiguration(manager)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    // region what the sheet returns

    @Test
    fun `a passkey - comes back with the answer for the server`() = runTest {
        val passkey = mockk<PublicKeyCredential> { every { authenticationResponseJson } returns ANSWER }
        coEvery { manager.getCredential(any<Context>(), any<GetCredentialRequest>()) } returns
            GetCredentialResponse(passkey)

        assertThat(getPasskey(context, REQUEST)).isEqualTo(PasskeySignIn.Signed(ANSWER))
    }

    @Test
    fun `something that is not a passkey - is a sheet that failed`() = runTest {
        val password = mockk<Credential> { every { type } returns "android.credentials.TYPE_PASSWORD_CREDENTIAL" }
        coEvery { manager.getCredential(any<Context>(), any<GetCredentialRequest>()) } returns
            GetCredentialResponse(password)

        val result = getPasskey(context, REQUEST)

        assertThat((result as PasskeySignIn.Failed).cause).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `an answer - is never printed`() {
        assertThat(PasskeySignIn.Signed(ANSWER).toString()).doesNotContain(ANSWER)
    }

    // endregion

    // region what it throws

    @Test
    fun `the user closes the sheet - is a cancel, not an error`() = runTest {
        assertThat(sheetThrows(GetCredentialCancellationException())).isEqualTo(PasskeySignIn.Cancelled)
    }

    @Test
    fun `no passkey on the device - is its own result`() = runTest {
        assertThat(sheetThrows(NoCredentialException())).isEqualTo(PasskeySignIn.NoPasskey)
    }

    @Test
    fun `a closed biometric prompt reported as not allowed - is a cancel too`() = runTest {
        val dismissed = GetPublicKeyCredentialDomException(NotAllowedError())

        assertThat(sheetThrows(dismissed)).isEqualTo(PasskeySignIn.Cancelled)
    }

    @Test
    fun `any other DOM error - is a sheet that failed`() = runTest {
        val thrown = GetPublicKeyCredentialDomException(AbortError())

        assertThat(sheetThrows(thrown)).isEqualTo(PasskeySignIn.Failed(thrown))
    }

    @Test
    fun `no credential provider, or passkeys not supported - can't be tried again`() = runTest {
        listOf<GetCredentialException>(
            GetCredentialProviderConfigurationException(),
            GetCredentialUnsupportedException(),
        ).forEach { thrown ->
            assertThat(sheetThrows(thrown)).isEqualTo(PasskeySignIn.Unavailable(thrown))
        }
    }

    @Test
    fun `an interrupted or unknown failure - is a sheet that failed, which can be tried again`() = runTest {
        listOf<GetCredentialException>(
            GetCredentialInterruptedException(),
            GetCredentialUnknownException(),
        ).forEach { thrown ->
            assertThat(sheetThrows(thrown)).isEqualTo(PasskeySignIn.Failed(thrown))
        }
    }

    @Test
    fun `any other exception - comes back as a failed sheet and does not escape`() = runTest {
        listOf(SecurityException(), IllegalStateException(), ClassCastException()).forEach { thrown ->
            assertThat(sheetThrows(thrown)).isEqualTo(PasskeySignIn.Failed(thrown))
        }
    }

    @Test
    fun `a manager that can't be created - comes back as a failed sheet`() = runTest {
        every { Auth0UniversalComponents.passkeyConfiguration } throws IllegalStateException("not initialised")

        assertThat(getPasskey(context, REQUEST)).isInstanceOf(PasskeySignIn.Failed::class.java)
    }

    @Test
    fun `cancelling the coroutine - is not swallowed`() = runTest {
        coEvery { manager.getCredential(any<Context>(), any<GetCredentialRequest>()) } throws CancellationException()

        val result = runCatching { getPasskey(context, REQUEST) }

        assertThat(result.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
    }

    @Test
    fun `an error that is not an exception - is not turned into a result`() = runTest {
        coEvery { manager.getCredential(any<Context>(), any<GetCredentialRequest>()) } throws OutOfMemoryError()

        val result = runCatching { getPasskey(context, REQUEST) }

        assertThat(result.exceptionOrNull()).isInstanceOf(OutOfMemoryError::class.java)
    }

    // endregion

    private suspend fun sheetThrows(thrown: Throwable): PasskeySignIn {
        coEvery { manager.getCredential(any<Context>(), any<GetCredentialRequest>()) } throws thrown
        return getPasskey(context, REQUEST)
    }

    private companion object {
        const val REQUEST = "{}"
        const val ANSWER = """{"id":"credential"}"""
    }
}
