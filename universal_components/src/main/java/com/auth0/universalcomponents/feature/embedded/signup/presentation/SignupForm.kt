package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles

// What Continue on the sign-up form hands on. Pure, so these rules are tested on their own.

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
