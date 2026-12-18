package com.auth0.universalcomponents.feature.mfachallenge

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MfaScreensTest {

    @Test
    fun `nothing set - every screen is the standard one`() {
        val screens = MfaScreens()

        assertThat(screens.authenticatorList).isNull()
        assertThat(screens.error).isNull()
        assertThat(screens.factors).isEmpty()
    }

    @Test
    fun `one screen set - that one is replaced and the others stay standard`() {
        val screens = MfaScreens { pushChallenge { _, _ -> } }

        assertThat(screens.factors).containsKey(MfaFactorId.Push)
        assertThat(screens.authenticatorList).isNull()
        assertThat(screens.error).isNull()
    }

    @Test
    fun `replace - a factor by its id - is the same as its typed shortcut`() {
        val byId = MfaScreens { replace(MfaFactorId.Push) { _, _ -> } }
        val byShortcut = MfaScreens { pushChallenge { _, _ -> } }

        assertThat(byId.factors.keys).isEqualTo(byShortcut.factors.keys)
    }

    @Test
    fun `typed shortcuts - phone and email - are kept under their own ids`() {
        val phone = MfaScreens { phoneChallenge { _, _ -> } }
        val email = MfaScreens { emailChallenge { _, _ -> } }
        val both = MfaScreens {
            phoneChallenge { _, _ -> }
            emailChallenge { _, _ -> }
        }

        assertThat(phone.factors.keys).containsExactly(MfaFactorId.Phone)
        assertThat(email.factors.keys).containsExactly(MfaFactorId.Email)
        assertThat(both.factors.keys).containsExactly(MfaFactorId.Phone, MfaFactorId.Email)
    }

    @Test
    fun `typed shortcut - totp - is kept under its own id`() {
        val totp = MfaScreens { totpChallenge { _, _ -> } }

        assertThat(totp.factors.keys).containsExactly(MfaFactorId.Totp)
    }

    @Test
    fun `typed shortcut - recovery code - is kept under its own id`() {
        val recovery = MfaScreens { recoveryCodeChallenge { _, _ -> } }

        assertThat(recovery.factors.keys).containsExactly(MfaFactorId.RecoveryCode)
    }

    @Test
    fun `phone set-up - the number has its own slot, and the code is the factor of its own id`() {
        val number = MfaScreens { phoneEnrollment { _, _ -> } }
        val code = MfaScreens { phoneEnrollmentCode { _, _ -> } }

        assertThat(number.phoneEnrollment).isNotNull()
        assertThat(number.factors).isEmpty()
        assertThat(code.phoneEnrollment).isNull()
        assertThat(code.factors.keys).containsExactly(MfaFactorId.PhoneEnrollment)
    }

    @Test
    fun `recovery code set-up - is the factor of its own id, not the sign-in's recovery code`() {
        val screens = MfaScreens { recoveryCodeEnrollment { _, _ -> } }

        assertThat(screens.factors.keys).containsExactly(MfaFactorId.RecoveryCodeEnrollment)
        assertThat(screens.factors).doesNotContainKey(MfaFactorId.RecoveryCode)
    }

    @Test
    fun `replace - several screens - are all kept`() {
        val screens = MfaScreens {
            authenticatorList { _, _ -> }
            error { _, _ -> }
            replace(MfaFactorId("other")) { _, _ -> }
        }

        assertThat(screens.authenticatorList).isNotNull()
        assertThat(screens.error).isNotNull()
        assertThat(screens.factors).containsKey(MfaFactorId("other"))
    }

    @Test
    fun `configuration - nothing set - is standard presentation with default words and screens`() {
        val configuration = MfaConfiguration()

        assertThat(configuration.presentation).isEqualTo(MfaPresentation.Standard)
        assertThat(configuration.screens.factors).isEmpty()
    }

    @Test
    fun `headless - holds the app's stream`() {
        val stream = MfaStepStream()

        val presentation = MfaPresentation.Headless(stream)

        assertThat(presentation.stream).isSameInstanceAs(stream)
    }
}
