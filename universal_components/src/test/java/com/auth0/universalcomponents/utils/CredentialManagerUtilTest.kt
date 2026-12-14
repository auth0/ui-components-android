package com.auth0.universalcomponents.utils

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.Credential
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.CreateCredentialInterruptedException
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.CreateCredentialUnsupportedException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.domerrors.AbortError
import androidx.credentials.exceptions.domerrors.NotAllowedError
import androidx.credentials.exceptions.publickeycredential.CreatePublicKeyCredentialDomException
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import com.auth0.universalcomponents.Auth0UniversalComponents
import com.auth0.universalcomponents.PasskeyConfiguration
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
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

    // region creating a passkey

    // The library builds its request from the offer with Android's JSON classes, which a unit test doesn't have, so
    // the two steps that need them are stood in for: building the request, and `createCredential`, which shows the sheet.

    @Test
    fun `a created passkey - comes back with the answer for the server`() = runTest {
        mockkStatic(CREDENTIAL_UTIL)
        every { passkeyCreationRequest(any()) } returns mockk()
        coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } returns ANSWER

        assertThat(createPasskey(context, REQUEST)).isEqualTo(PasskeyCreation.Created(ANSWER))
    }

    @Test
    fun `a created passkey - is never printed`() {
        assertThat(PasskeyCreation.Created(ANSWER).toString()).doesNotContain(ANSWER)
    }

    @Test
    fun `the sheet closed, or failed in a way that can be tried again - is not created`() = runTest {
        listOf<Exception>(
            CreateCredentialCancellationException(),
            CreateCredentialInterruptedException(),
            CreateCredentialUnknownException(),
            CreatePublicKeyCredentialDomException(NotAllowedError()),
            CreatePublicKeyCredentialDomException(AbortError()),
            // What the library throws for a manager it can't create.
            IllegalStateException(),
            SecurityException(),
            // From the sheet, not from building the request: nothing says the offer is at fault.
            IllegalArgumentException(),
        ).forEach { thrown ->
            assertThat(createSheetThrows(thrown)).isEqualTo(PasskeyCreation.NotCreated(thrown))
        }
    }

    @Test
    fun `no way to create a passkey here - can't be tried again`() = runTest {
        listOf<Exception>(
            CreateCredentialProviderConfigurationException(),
            CreateCredentialUnsupportedException(),
            CreateCredentialNoCreateOptionException(),
        ).forEach { thrown ->
            assertThat(createSheetThrows(thrown)).isEqualTo(PasskeyCreation.Unavailable(thrown))
        }
    }

    @Test
    fun `an offer that can't be built into a request - can't be tried again, and nothing of it is kept`() = runTest {
        listOf<Exception>(
            IllegalArgumentException("Bad JSON at $OFFER"),
            IllegalStateException("Bad JSON at $OFFER"),
            ClassCastException("Bad JSON at $OFFER"),
        ).forEach { thrown ->
            val cause = (requestThrows(thrown) as PasskeyCreation.Unavailable).cause

            assertThat(cause.message).doesNotContain(OFFER)
            assertThat(cause.message).contains(thrown.javaClass.name)
        }
        coVerify(exactly = 0) { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) }
    }

    @Test
    fun `an error that is not an exception, while building the request - is not turned into a result`() = runTest {
        val result = runCatching { requestThrows(OutOfMemoryError()) }

        assertThat(result.exceptionOrNull()).isInstanceOf(OutOfMemoryError::class.java)
    }

    @Test
    fun `cancelling the coroutine while creating - is not swallowed`() = runTest {
        val result = runCatching { createSheetThrows(CancellationException()) }

        assertThat(result.exceptionOrNull()).isInstanceOf(CancellationException::class.java)
    }

    @Test
    fun `an error that is not an exception, while creating - is not turned into a result`() = runTest {
        val result = runCatching { createSheetThrows(OutOfMemoryError()) }

        assertThat(result.exceptionOrNull()).isInstanceOf(OutOfMemoryError::class.java)
    }

    // endregion

    private suspend fun createSheetThrows(thrown: Throwable): PasskeyCreation {
        mockkStatic(CREDENTIAL_UTIL)
        every { passkeyCreationRequest(any()) } returns mockk()
        coEvery { createCredential(any(), any<CreatePublicKeyCredentialRequest>()) } throws thrown
        return createPasskey(context, REQUEST)
    }

    private suspend fun requestThrows(thrown: Throwable): PasskeyCreation {
        mockkStatic(CREDENTIAL_UTIL)
        every { passkeyCreationRequest(any()) } throws thrown
        return createPasskey(context, OFFER)
    }

    private suspend fun sheetThrows(thrown: Throwable): PasskeySignIn {
        coEvery { manager.getCredential(any<Context>(), any<GetCredentialRequest>()) } throws thrown
        return getPasskey(context, REQUEST)
    }

    private companion object {
        const val REQUEST = "{}"
        const val ANSWER = """{"id":"credential"}"""
        const val OFFER = """{"challenge":"single-use-challenge","user":{"id":"new-user"}}"""
        const val CREDENTIAL_UTIL = "com.auth0.universalcomponents.utils.CredentialManagerUtilKt"
    }
}
