package com.auth0.universalcomponents.feature.embedded.presentation.components

import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.domain.model.LoginOption
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LoginAlternativeButtonTest {

    @Test
    fun `the username path - says Username, since it asks for a username before any password`() {
        assertThat(LoginOption.Username.continueWithTitle).isEqualTo(R.string.embedded_login_continue_with_username)
    }

    @Test
    fun `the email and phone paths - keep their own words`() {
        assertThat(LoginOption.EmailOtp.continueWithTitle).isEqualTo(R.string.embedded_login_continue_with_email)
        assertThat(LoginOption.PhoneOtp.continueWithTitle).isEqualTo(R.string.embedded_login_continue_with_phone)
    }

    @Test
    fun `the passkey - says Passkey, with its own icon`() {
        assertThat(LoginOption.Passkey.continueWithTitle).isEqualTo(R.string.embedded_login_continue_with_passkey)
        assertThat(LoginOption.Passkey.continueWithIcon).isEqualTo(R.drawable.ic_passkey)
    }

    @Test
    fun `no two ways on the first screen - share a button title`() {
        val titles = listOf(LoginOption.EmailOtp, LoginOption.PhoneOtp, LoginOption.Username, LoginOption.Passkey)
            .map { it.continueWithTitle }

        assertThat(titles.toSet()).hasSize(titles.size)
    }
}
