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

    @Test
    fun `search - a name of several words typed with its space - finds it`() {
        assertThat(countries.matching("united kingdom").map { it.name }).containsExactly("UnitedKingdom")
        assertThat(countries.matching("South K").map { it.name }).containsExactly("SouthKorea")
        assertThat(countries.matching("New Zea").map { it.name }).containsExactly("NewZealand")
    }

    @Test
    fun `search - a space left at the end or the start - changes nothing`() {
        assertThat(countries.matching("Germany ").map { it.name }).containsExactly("Germany")
        assertThat(countries.matching("  germany").map { it.name }).containsExactly("Germany")
        assertThat(countries.matching(" 44 ")).isEqualTo(countries.matching("44"))
    }

    @Test
    fun `search - only spaces - keeps every country`() {
        assertThat(countries.matching("   ")).isEqualTo(countries)
    }

    @Test
    fun `display name - puts a space between the words of the identifier`() {
        fun shown(name: String) = countries.first { it.name == name }.displayName

        assertThat(shown("UnitedKingdom")).isEqualTo("United Kingdom")
        assertThat(shown("SouthKorea")).isEqualTo("South Korea")
        assertThat(shown("USVirginIslands")).isEqualTo("US Virgin Islands")
        assertThat(shown("Germany")).isEqualTo("Germany")
    }

    @Test
    fun `display name - of every country - only adds spaces, and leaves no run-together words`() {
        countries.forEach { country ->
            assertThat(country.displayName.replace(" ", "")).isEqualTo(country.name)
            assertThat(Regex("[a-z][A-Z]").containsMatchIn(country.displayName)).isFalse()
        }
    }
}
