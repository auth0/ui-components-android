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
 * Broad on purpose, so a rule is never stricter than the server: a letter, digit or symbol of any script counts. The
 * length is in UTF-16 units, as the server counts it.
 */
internal fun PasswordRule.isMetBy(password: String): Boolean = when (this) {
    is PasswordRule.MinLength -> password.length >= length
    is PasswordRule.Contains -> password.codePoints().anyMatch { it.isOf(type) }
}

private fun Int.isOf(type: CharacterType): Boolean = when (type) {
    CharacterType.LOWERCASE -> Character.isLowerCase(this)
    CharacterType.UPPERCASE -> Character.isUpperCase(this)
    CharacterType.NUMBER -> isNumber()
    // A space counts too, as the server's policy counts it. An accent typed on its own belongs to its letter.
    CharacterType.SPECIAL -> !Character.isLetter(this) && !isNumber() && Character.getType(this) !in MARKS
}

private fun Int.isNumber(): Boolean = Character.getType(this) in NUMBERS

private val NUMBERS = setOf(
    Character.DECIMAL_DIGIT_NUMBER.toInt(),
    Character.LETTER_NUMBER.toInt(),
    Character.OTHER_NUMBER.toInt(),
)

private val MARKS = setOf(
    Character.NON_SPACING_MARK.toInt(),
    Character.ENCLOSING_MARK.toInt(),
    Character.COMBINING_SPACING_MARK.toInt(),
)
