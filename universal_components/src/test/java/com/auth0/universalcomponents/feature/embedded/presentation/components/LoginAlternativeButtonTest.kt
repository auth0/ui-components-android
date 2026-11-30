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
    fun `a password alone - keeps the password words, though it is never a first screen`() {
        assertThat(LoginOption.Password.continueWithTitle).isEqualTo(R.string.embedded_login_continue_with_password)
    }

    @Test
    fun `no two ways on the first screen - share a button title`() {
        val titles = listOf(LoginOption.EmailOtp, LoginOption.PhoneOtp, LoginOption.Username)
            .map { it.continueWithTitle }

        assertThat(titles.toSet()).hasSize(titles.size)
    }
}
