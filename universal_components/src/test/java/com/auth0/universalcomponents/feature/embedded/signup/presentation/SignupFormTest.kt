package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SignupFormTest {

    @Test
    fun `typed - in sending order, required first, whatever order the form gives`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Phone), listOf(SignupKind.Email)))

        assertThat(draft.typedFrom(listOf(EMAIL, PHONE), entryKind = null)).containsExactly(PHONE, EMAIL).inOrder()
    }

    @Test
    fun `typed - an empty optional value is left out`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Email), listOf(SignupKind.Phone)))

        assertThat(draft.typedFrom(listOf(EMAIL, PHONE.copy(value = " ")), entryKind = null)).containsExactly(EMAIL)
    }

    @Test
    fun `typed - a verified kind keeps its value, whatever the form says`() {
        val draft = draft(BOTH, typed = listOf(EMAIL), verified = setOf(SignupKind.Email))
        val other = SignupIdentifier(SignupKind.Email, "other@example.com")

        assertThat(draft.typedFrom(listOf(other, PHONE), entryKind = null)).containsExactly(EMAIL, PHONE).inOrder()
    }

    @Test
    fun `typed - a form for one kind takes only that one, and keeps the rest`() {
        val draft = draft(BOTH, typed = listOf(EMAIL, PHONE), verified = setOf(SignupKind.Email))
        val retyped = SignupIdentifier(SignupKind.Email, "jane.doe@example.com")
        val ignored = SignupIdentifier(SignupKind.Phone, "+15550000000")

        assertThat(draft.typedFrom(listOf(retyped, ignored), entryKind = SignupKind.Email))
            .containsExactly(retyped, PHONE).inOrder()
    }

    @Test
    fun `complete - every required kind has a value`() {
        assertThat(BOTH.isCompleteIn(listOf(EMAIL, PHONE))).isTrue()
        assertThat(BOTH.isCompleteIn(listOf(EMAIL))).isFalse()
        assertThat(SignupRoles(listOf(SignupKind.Email), listOf(SignupKind.Phone)).isCompleteIn(listOf(EMAIL))).isTrue()
    }

    @Test
    fun `same - an email ignoring case and spaces, a number exactly, never another kind`() {
        assertThat(EMAIL.isSameAs(SignupIdentifier(SignupKind.Email, " JANE@example.com "))).isTrue()
        assertThat(EMAIL.isSameAs(SignupIdentifier(SignupKind.Email, "jane.doe@example.com"))).isFalse()
        assertThat(PHONE.isSameAs(SignupIdentifier(SignupKind.Phone, "+15551234567"))).isTrue()
        assertThat(PHONE.isSameAs(SignupIdentifier(SignupKind.Phone, "+15551234568"))).isFalse()
        assertThat(EMAIL.isSameAs(SignupIdentifier(SignupKind.Phone, ADDRESS))).isFalse()
    }

    private fun draft(
        roles: SignupRoles,
        typed: List<SignupIdentifier> = emptyList(),
        verified: Set<SignupKind> = emptySet(),
    ) = SignupDraft(roles, SignupNext.AskFor(roles.all), typed, verified)

    private companion object {
        const val ADDRESS = "jane@example.com"
        val EMAIL = SignupIdentifier(SignupKind.Email, ADDRESS)
        val PHONE = SignupIdentifier(SignupKind.Phone, "+15551234567")
        val BOTH = SignupRoles(listOf(SignupKind.Email, SignupKind.Phone))
    }
}
