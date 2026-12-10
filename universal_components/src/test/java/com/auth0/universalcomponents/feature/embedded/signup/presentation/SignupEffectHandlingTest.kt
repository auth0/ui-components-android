package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Assert.assertThrows
import org.junit.Test

/** What the host does for each effect: who is told, in what order, and who is not told at all. */
class SignupEffectHandlingTest {

    private val credentials = mockk<Credentials>()

    /** Records what the app was told, in order. */
    private val told = mutableListOf<String>()

    private fun SignupEffect.handled(onAuthenticated: (Credentials) -> Unit = { told += "authenticated" }) = handle(
        onAuthenticated = onAuthenticated,
        onAccountCreated = { told += "created" },
        onVerified = { kind -> told += "verified ${kind.name}" },
        onShowPasskeySheet = { requestJson -> told += "sheet $requestJson" },
        onExit = { told += "exit" },
    )

    @Test
    fun `a new account - the app takes the credentials first, then is told the account was created`() {
        SignupEffect.AccountCreated(credentials).handled()

        assertThat(told).containsExactly("authenticated", "created").inOrder()
    }

    @Test
    fun `an existing account signed in - the app takes the credentials and is not told one was created`() {
        SignupEffect.SignedIn(credentials).handled()

        assertThat(told).containsExactly("authenticated")
    }

    @Test
    fun `the credentials are the ones the effect carries`() {
        var received: Credentials? = null

        SignupEffect.AccountCreated(credentials).handled(onAuthenticated = { received = it })

        assertThat(received).isSameInstanceAs(credentials)
    }

    @Test
    fun `the app fails to take the credentials - it is not told an account was created`() {
        assertThrows(IllegalStateException::class.java) {
            SignupEffect.AccountCreated(credentials).handled(onAuthenticated = { error("couldn't save") })
        }

        assertThat(told).isEmpty()
    }

    @Test
    fun `the passkey sheet - is shown for the offer, and no one is told about credentials or accounts`() {
        SignupEffect.ShowPasskeySheet(OFFER).handled()

        assertThat(told).containsExactly("sheet $OFFER")
    }

    @Test
    fun `a verified identifier or leaving - tells no one about credentials or accounts`() {
        SignupEffect.Verified(SignupKind.Email).handled()
        SignupEffect.Exit.handled()

        assertThat(told).containsExactly("verified Email", "exit").inOrder()
    }

    private companion object {
        const val OFFER = """{"challenge":"c"}"""
    }
}
