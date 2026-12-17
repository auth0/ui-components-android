package com.auth0.universalcomponents.feature.mfachallenge.presentation.screens

import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MfaCountryStepTest {

    private val countries = Country.countries

    @Test
    fun `search - nothing typed - every country stays`() {
        assertThat(countries.matching("")).isEqualTo(countries)
    }

    @Test
    fun `search - a name - keeps the countries that begin with it, whatever the case`() {
        val found = countries.matching("india")

        assertThat(found).isNotEmpty()
        assertThat(found.all { it.name.startsWith("india", ignoreCase = true) }).isTrue()
    }

    @Test
    fun `search - a dial code - keeps the countries that begin with it`() {
        val found = countries.matching("+91")

        assertThat(found).isNotEmpty()
        assertThat(found.all { it.phoneCode.startsWith("+91") }).isTrue()
    }

    @Test
    fun `search - a dial code without the plus - finds the same countries as with it`() {
        val withPlus = countries.matching("+44")

        assertThat(withPlus).isNotEmpty()
        assertThat(countries.matching("44")).isEqualTo(withPlus)
    }

    @Test
    fun `search - only the plus - keeps every country`() {
        assertThat(countries.matching("+")).isEqualTo(countries)
    }

    @Test
    fun `search - nothing matches - the list is empty`() {
        assertThat(countries.matching("zzzz")).isEmpty()
    }
}
