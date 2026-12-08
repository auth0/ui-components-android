package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.SignupPasswordComplexity.CharacterType
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.PasswordPolicy

/** One rule of the server's password policy, as the password screen lists it. */
internal sealed interface PasswordRule {

    data class MinLength(val length: Int) : PasswordRule

    data class Contains(val type: CharacterType) : PasswordRule
}

/**
 * The rules the server sent, as the screen lists them: the length first, then each kind of character, in its order.
 */
internal val PasswordPolicy.rules: List<PasswordRule>
    get() = listOfNotNull(minLength.takeIf { it > 0 }?.let(PasswordRule::MinLength)) +
        characterTypes.map(PasswordRule::Contains)

/** A password is given and meets every rule; with no rules, any password that isn't empty. */
internal fun List<PasswordRule>.areMetBy(password: String): Boolean =
    password.isNotEmpty() && all { it.isMetBy(password) }

/**
 * The server's own character sets: a-z, A-Z, 0-9 and its special characters, so a ticked rule is one the server
 * counts. The length is in UTF-16 units, as the server counts it.
 */
internal fun PasswordRule.isMetBy(password: String): Boolean = when (this) {
    is PasswordRule.MinLength -> password.length >= length
    is PasswordRule.Contains -> password.codePoints().anyMatch { it.isOf(type) }
}

private fun Int.isOf(type: CharacterType): Boolean = when (type) {
    CharacterType.LOWERCASE -> this in 'a'.code..'z'.code
    CharacterType.UPPERCASE -> this in 'A'.code..'Z'.code
    CharacterType.NUMBER -> this in '0'.code..'9'.code
    // Below 0x80 only: toChar() would drop the high bits of a code point above it.
    CharacterType.SPECIAL -> this < ASCII_END && SPECIAL.indexOf(toChar()) >= 0
}

/** The server's special characters, a space included. */
private const val SPECIAL = " !\"#\$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

private const val ASCII_END = 0x80
