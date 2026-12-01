package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.feature.embedded.presentation.screens.EMAIL_PATTERN
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.auth0.universalcomponents.utils.ValidationUtil

// What the sign-up form draws and what Continue on it hands on. Pure, so these rules are tested on their own.

/**
 * What the form holds now, in sending order: required kinds first, email before phone, an empty one left out. A
 * verified kind keeps its value. A form that asks for one kind only, [entryKind], takes that one and keeps the rest.
 */
internal fun SignupDraft.typedFrom(
    identifiers: List<SignupIdentifier>,
    entryKind: SignupKind?,
): List<SignupIdentifier> = (roles.all + listOfNotNull(entryKind)).distinct().mapNotNull { kind ->
    val fromForm = if (entryKind != null) kind == entryKind else kind !in verified
    if (fromForm) {
        identifiers.firstOrNull { it.kind == kind && it.value.isNotBlank() }
    } else {
        typed.firstOrNull { it.kind == kind }
    }
}

/** Every required kind has a value in [typed]. */
internal fun SignupRoles.isCompleteIn(typed: List<SignupIdentifier>): Boolean =
    required.all { kind -> typed.any { it.kind == kind } }

/**
 * The same value, so sending it again would only cancel the code already on its way: an email ignoring case and the
 * spaces around it, a number exactly (it is in E.164 form).
 */
internal fun SignupIdentifier.isSameAs(other: SignupIdentifier): Boolean = kind == other.kind && when (kind) {
    SignupKind.Email -> value.trim().equals(other.value.trim(), ignoreCase = true)
    SignupKind.Phone -> value == other.value
}

/** One row of the form: what it asks for, whether it must be filled, and whether it is verified, so it can't change. */
internal data class SignupFormRow(val kind: SignupKind, val isRequired: Boolean, val isLocked: Boolean)

/** The rows of the form, email above phone, whatever the order they are sent in. */
internal fun SignupDraft.formRows(): List<SignupFormRow> = SignupKind.entries
    .filter { it in roles.all }
    .map { SignupFormRow(it, isRequired = it in roles.required, isLocked = it in verified) }

/** What one field holds, judged by the format its kind takes. */
internal enum class FieldEntry { Empty, Valid, Invalid }

/** [text] is an email as typed, or the digits of a phone number after its country's dial code. */
internal fun SignupKind.entryOf(text: String): FieldEntry = when {
    text.isBlank() -> FieldEntry.Empty
    isFormatted(text) -> FieldEntry.Valid
    else -> FieldEntry.Invalid
}

private fun SignupKind.isFormatted(text: String): Boolean = when (this) {
    SignupKind.Email -> EMAIL_PATTERN.matches(text.trim())
    // Known limit: only a minimum length, with no per-country rule or maximum, as on the login phone screen and in MFA
    // enrollment, so a short number can pass here and be refused by the server. The three are to change together.
    SignupKind.Phone -> ValidationUtil.isValidPhoneNumber(text)
}

/** The row still to fill or fix: not a verified one, and not an optional one left empty. */
private fun SignupFormRow.needsWork(text: String): Boolean = !isLocked && when (kind.entryOf(text)) {
    FieldEntry.Valid -> false
    FieldEntry.Empty -> isRequired
    FieldEntry.Invalid -> true
}

/** The first row to fill or fix, given what each kind holds in [texts]; null when Continue can go on. */
internal fun List<SignupFormRow>.firstToFix(texts: Map<SignupKind, String>): SignupFormRow? =
    firstOrNull { it.needsWork(texts[it.kind].orEmpty()) }

/** The row Return moves to from [kind]: the next one that can be edited; null after the last, where it goes on. */
internal fun List<SignupFormRow>.nextEditableAfter(kind: SignupKind): SignupFormRow? =
    dropWhile { it.kind != kind }.drop(1).firstOrNull { !it.isLocked }

/**
 * Where the focus goes when the form appears and when a request ends: the row with a server error, else the one the
 * user came back to change ([returnedFrom], the screen Edit or Back left), else the first to fill or fix, else the first
 * that can be edited. Never a verified row.
 */
internal fun List<SignupFormRow>.focusTarget(
    texts: Map<SignupKind, String>,
    errorKind: SignupKind?,
    returnedFrom: SignupKind? = null,
): SignupFormRow? =
    editable(errorKind) ?: editable(returnedFrom) ?: firstToFix(texts) ?: firstOrNull { !it.isLocked }

private fun List<SignupFormRow>.editable(kind: SignupKind?): SignupFormRow? =
    firstOrNull { !it.isLocked && it.kind == kind }
