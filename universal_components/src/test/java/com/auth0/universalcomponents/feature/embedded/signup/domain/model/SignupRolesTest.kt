package com.auth0.universalcomponents.feature.embedded.signup.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SignupRolesTest {

    @Test
    fun `kinds come out in kind order, email before phone, each once`() {
        val roles = SignupRoles(
            required = listOf(SignupKind.Phone, SignupKind.Email, SignupKind.Phone),
            optional = emptyList(),
        )

        assertThat(roles.required).containsExactly(SignupKind.Email, SignupKind.Phone).inOrder()
    }

    @Test
    fun `a required kind is never also optional`() {
        val roles = SignupRoles(
            required = listOf(SignupKind.Email),
            optional = listOf(SignupKind.Phone, SignupKind.Email),
        )

        assertThat(roles.optional).containsExactly(SignupKind.Phone)
        assertThat(roles.all).containsExactly(SignupKind.Email, SignupKind.Phone).inOrder()
    }

    @Test
    fun `a passkey is not required unless the roles say so`() {
        assertThat(SignupRoles(required = listOf(SignupKind.Email)).requiresPasskey).isFalse()
        assertThat(SignupRoles(required = listOf(SignupKind.Email), requiresPasskey = true).requiresPasskey).isTrue()
    }

    @Test
    fun `all - required first, then optional`() {
        val roles = SignupRoles(required = listOf(SignupKind.Phone), optional = listOf(SignupKind.Email))

        assertThat(roles.all).containsExactly(SignupKind.Phone, SignupKind.Email).inOrder()
    }
}
