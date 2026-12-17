package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.feature.mfachallenge.MfaConfiguration
import com.auth0.universalcomponents.feature.mfachallenge.MfaPresentation
import com.auth0.universalcomponents.feature.mfachallenge.MfaScreens
import com.auth0.universalcomponents.feature.mfachallenge.MfaStepStream
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The app's MFA customization as the set-up after a sign-up uses it: words and screens kept, and always drawn here. */
class SignupSetUpConfigurationTest {

    @Test
    fun `a standard configuration - is used as it is`() {
        val configuration = MfaConfiguration(screens = MfaScreens { error { _, _ -> } })

        assertThat(configuration.forSignup()).isSameInstanceAs(configuration)
    }

    @Test
    fun `a headless configuration - is drawn by the library, with the app's words and screens kept`() {
        val headless = MfaConfiguration(
            screens = MfaScreens { error { _, _ -> } },
            presentation = MfaPresentation.Headless(MfaStepStream()),
        )

        val forSignup = headless.forSignup()

        assertThat(forSignup.presentation).isEqualTo(MfaPresentation.Standard)
        assertThat(forSignup.messages).isSameInstanceAs(headless.messages)
        assertThat(forSignup.screens).isSameInstanceAs(headless.screens)
    }
}
