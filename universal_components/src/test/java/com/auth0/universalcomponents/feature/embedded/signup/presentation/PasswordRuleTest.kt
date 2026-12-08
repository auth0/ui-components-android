package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.SignupPasswordComplexity.CharacterType
import com.auth0.universalcomponents.data.embeddedauth.passwordPolicy
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class PasswordRuleTest {

    @Test
    fun `rules - the length first, then each kind of character, in the server's order`() {
        val password = passwordPolicy(minLength = 8, types = listOf(CharacterType.NUMBER, CharacterType.LOWERCASE))

        assertThat(password.rules).containsExactly(
            PasswordRule.MinLength(8),
            PasswordRule.Contains(CharacterType.NUMBER),
            PasswordRule.Contains(CharacterType.LOWERCASE),
        ).inOrder()
    }

    @Test
    fun `rules - no length to meet - is left out`() {
        assertThat(passwordPolicy(minLength = 0, types = emptyList()).rules).isEmpty()
    }

    @Test
    fun `length - counts every character typed`() {
        val rule = PasswordRule.MinLength(8)

        assertThat(rule.isMetBy("1234567")).isFalse()
        assertThat(rule.isMetBy("12345678")).isTrue()
        assertThat(rule.isMetBy("   spaces ")).isTrue()
    }

    @Test
    fun `length - in UTF-16 units, so an emoji counts twice`() {
        val rule = PasswordRule.MinLength(8)

        assertThat(rule.isMetBy("😀".repeat(3))).isFalse()
        assertThat(rule.isMetBy("😀".repeat(4))).isTrue()
    }

    @Test
    fun `rules - a length below 0 - is left out`() {
        assertThat(passwordPolicy(minLength = -1, types = emptyList()).rules).isEmpty()
    }

    @Test
    fun `each kind - counts only the server's characters, so a tick is one the server counts`() {
        listOf(
            Triple(CharacterType.LOWERCASE, "ABCa", true),
            Triple(CharacterType.LOWERCASE, "ABCé", false),
            Triple(CharacterType.LOWERCASE, "ABC1", false),
            Triple(CharacterType.UPPERCASE, "abcZ", true),
            Triple(CharacterType.UPPERCASE, "abcÉ", false),
            Triple(CharacterType.UPPERCASE, "abc1", false),
            Triple(CharacterType.NUMBER, "abc9", true),
            Triple(CharacterType.NUMBER, "abc٣", false),
            Triple(CharacterType.NUMBER, "abcⅣ", false),
            Triple(CharacterType.NUMBER, "abcd", false),
            Triple(CharacterType.SPECIAL, "abc!", true),
            Triple(CharacterType.SPECIAL, "abc d", true),
            Triple(CharacterType.SPECIAL, "abc_", true),
            Triple(CharacterType.SPECIAL, "abc~", true),
            Triple(CharacterType.SPECIAL, "abc\\", true),
            Triple(CharacterType.SPECIAL, "abc€", false),
            Triple(CharacterType.SPECIAL, "abcé", false),
            Triple(CharacterType.SPECIAL, "abc😀", false),
            Triple(CharacterType.SPECIAL, "abc1", false),
        ).forEach { (type, password, isMet) ->
            assertWithMessage("$type in $password").that(PasswordRule.Contains(type).isMetBy(password)).isEqualTo(isMet)
        }
    }

    @Test
    fun `special - is exactly the server's 33 characters`() {
        val special = PasswordRule.Contains(CharacterType.SPECIAL)

        val counted = (0 until 0x80).filter { special.isMetBy(it.toChar().toString()) }

        assertThat(counted.map(Int::toChar).joinToString("")).isEqualTo(" !\"#\$%&'()*+,-./:;<=>?@[\\]^_`{|}~")
    }

    @Test
    fun `every rule - must be met, and an empty password never is`() {
        val rules = passwordPolicy(minLength = 8, types = listOf(CharacterType.LOWERCASE, CharacterType.NUMBER)).rules

        assertThat(rules.areMetBy("sunrise42")).isTrue()
        assertThat(rules.areMetBy("sunrise")).isFalse()
        assertThat(rules.areMetBy("SUNRISE42")).isFalse()
        assertThat(emptyList<PasswordRule>().areMetBy("")).isFalse()
        assertThat(emptyList<PasswordRule>().areMetBy(" ")).isTrue()
    }
}
