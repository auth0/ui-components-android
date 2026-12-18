package com.auth0.universalcomponents.presentation

import android.content.Context
import com.auth0.android.Auth0
import com.auth0.android.authentication.AuthenticationException
import com.auth0.android.provider.WebAuthProvider
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.Auth0UniversalComponents
import com.auth0.universalcomponents.data.TokenManager
import com.auth0.universalcomponents.domain.network.Result
import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Date

class LoginHandlerTest {

    private val account: Auth0 = mockk()
    private val builder: WebAuthProvider.Builder = mockk()
    private val context: Context = mockk()

    private val stepUpScope = "read:me:factors read:me:authentication_methods"

    @Before
    fun setup() {
        mockkObject(Auth0UniversalComponents)
        mockkStatic(WebAuthProvider::class)

        every { Auth0UniversalComponents.account } returns account
        every { Auth0UniversalComponents.scheme } returns "demo"
        every { Auth0UniversalComponents.tokenProvider } returns mockk()
        every { account.domain } returns "test.auth0.com"

        every { WebAuthProvider.login(account) } returns builder
        every { builder.withScheme(any()) } returns builder
        every { builder.withScope(any()) } returns builder
        every { builder.withAudience(any()) } returns builder
    }

    @After
    fun tearDown() {
        TokenManager.setInstance(null)
        unmockkAll()
    }

    @Test
    fun `mfaRecoveryHandler - user closes the browser - returns an error instead of throwing`() = runTest {
        val canceled = AuthenticationException(
            "a0.authentication_canceled",
            "The user closed the browser app and the authentication was canceled."
        )
        coEvery { builder.await(any<Context>()) } throws canceled

        val result = mfaRecoveryHandler(context, stepUpScope)

        assertThat(result).isInstanceOf(Result.Error::class.java)
        assertThat((result as Result.Error).error.cause).isSameInstanceAs(canceled)
    }

    @Test
    fun `mfaRecoveryHandler - step-up succeeds - returns the API credentials for the asked scope and audience`() = runTest {
        val expiresAt = Date()
        val credentials: Credentials = mockk {
            every { accessToken } returns "access-token"
            every { type } returns "Bearer"
            every { this@mockk.expiresAt } returns expiresAt
            every { this@mockk.scope } returns stepUpScope
        }
        coEvery { builder.await(any<Context>()) } returns credentials

        val result = mfaRecoveryHandler(context, stepUpScope)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val apiCredentials = (result as Result.Success).data
        assertThat(apiCredentials.accessToken).isEqualTo("access-token")
        assertThat(apiCredentials.scope).isEqualTo(stepUpScope)
        verify { builder.withScope(stepUpScope) }
        verify { builder.withAudience("https://test.auth0.com/me/") }
    }

    @Test
    fun `mfaRecoveryHandler - coroutine cancelled - rethrows the cancellation`() = runTest {
        coEvery { builder.await(any<Context>()) } throws CancellationException("left the screen")

        val thrown = runCatching { mfaRecoveryHandler(context, stepUpScope) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }
}
