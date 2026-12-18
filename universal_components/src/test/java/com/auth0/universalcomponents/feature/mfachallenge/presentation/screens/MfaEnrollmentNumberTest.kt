package com.auth0.universalcomponents.feature.mfachallenge.presentation.screens

import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MfaEnrollmentNumberTest {

    private fun country(phoneCode: String) = Country.countries.first { it.phoneCode == phoneCode }

    @Test
    fun `dialledFrom - a number with the 0 people write at home - drops it`() {
        assertThat(country("+44").dialledFrom("07700900123")).isEqualTo("7700900123")
    }

    @Test
    fun `dialledFrom - a number without it - is kept as it is`() {
        assertThat(country("+44").dialledFrom("7700900123")).isEqualTo("7700900123")
    }

    @Test
    fun `dialledFrom - a country whose numbers start with 0 - keeps it`() {
        listOf("+39", "+378", "+225", "+229", "+241").forEach { code ->
            assertThat(country(code).dialledFrom("0612345678")).isEqualTo("0612345678")
        }
    }

    @Test
    fun `dialledFrom - an international prefix typed as the number - is not a number`() {
        assertThat(country("+44").dialledFrom("00447700900123")).isNull()
    }

    @Test
    fun `dialledFrom - only the 0 - leaves nothing to dial`() {
        assertThat(country("+44").dialledFrom("0")).isEmpty()
    }
}
