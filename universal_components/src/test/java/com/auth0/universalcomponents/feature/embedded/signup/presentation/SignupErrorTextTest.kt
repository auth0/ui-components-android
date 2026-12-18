package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** The words of a full-screen sign-up error, pinned apart from the composable that draws them. */
class SignupErrorTextTest {

    @Test
    fun `a set-up to run - is worded as a sign-up that ended, in case it is ever shown`() {
        val setUp = SignupError.SetUpRequired(listOf(EnrollmentOption.Phone))

        assertThat(setUp.textRes).isEqualTo(R.string.embedded_signup_error_ended)
    }

    @Test
    fun `a tenant that wants more than a sign-up gives - and an ending the server did not explain - say the same`() {
        assertThat(SignupError.MoreStepsRequired.textRes).isEqualTo(R.string.embedded_signup_error_ended)
        assertThat(SignupError.Ended.textRes).isEqualTo(R.string.embedded_signup_error_ended)
    }

    @Test
    fun `errors that name their own cause - keep their own words`() {
        assertThat(SignupError.Denied.textRes).isEqualTo(R.string.embedded_signup_error_denied)
        assertThat(SignupError.Network.textRes).isEqualTo(R.string.embedded_login_error_network)
        assertThat(SignupError.Unavailable.textRes).isEqualTo(R.string.embedded_signup_unavailable_message)
    }
}
