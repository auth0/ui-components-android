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

    @Test
    fun `rows - email above phone, whatever order they are sent in`() {
        val phoneFirst = draft(SignupRoles(listOf(SignupKind.Phone), listOf(SignupKind.Email)))

        assertThat(phoneFirst.formRows()).containsExactly(
            SignupFormRow(SignupKind.Email, isRequired = false, isLocked = false),
            SignupFormRow(SignupKind.Phone, isRequired = true, isLocked = false),
        ).inOrder()
    }

    @Test
    fun `rows - a verified kind is locked`() {
        val rows = draft(BOTH, verified = setOf(SignupKind.Email)).formRows()

        assertThat(rows.map { it.isLocked }).containsExactly(true, false).inOrder()
    }

    @Test
    fun `entry - empty, good or wrong, by what the kind takes`() {
        assertThat(SignupKind.Email.entryOf("  ")).isEqualTo(FieldEntry.Empty)
        assertThat(SignupKind.Email.entryOf(" jane@example.com ")).isEqualTo(FieldEntry.Valid)
        assertThat(SignupKind.Email.entryOf("jane@")).isEqualTo(FieldEntry.Invalid)
        assertThat(SignupKind.Phone.entryOf("")).isEqualTo(FieldEntry.Empty)
        assertThat(SignupKind.Phone.entryOf("5551234567")).isEqualTo(FieldEntry.Valid)
        assertThat(SignupKind.Phone.entryOf("555")).isEqualTo(FieldEntry.Invalid)
    }

    @Test
    fun `to fix - both required and empty - the email is first`() {
        assertThat(rowsOf(BOTH).firstToFix(texts())?.kind).isEqualTo(SignupKind.Email)
    }

    @Test
    fun `to fix - the email good and the phone empty - the phone`() {
        assertThat(rowsOf(BOTH).firstToFix(texts(email = ADDRESS))?.kind).isEqualTo(SignupKind.Phone)
    }

    @Test
    fun `to fix - both good - nothing, so Continue is on`() {
        assertThat(rowsOf(BOTH).firstToFix(texts(email = ADDRESS, phone = "5551234567"))).isNull()
    }

    @Test
    fun `to fix - an optional kind left empty - is no work`() {
        assertThat(rowsOf(OPTIONAL_PHONE).firstToFix(texts(email = ADDRESS))).isNull()
    }

    @Test
    fun `to fix - an optional kind with something wrong - is work`() {
        assertThat(rowsOf(OPTIONAL_PHONE).firstToFix(texts(email = ADDRESS, phone = "555"))?.kind)
            .isEqualTo(SignupKind.Phone)
    }

    @Test
    fun `to fix - a verified kind - is never work`() {
        val rows = draft(BOTH, verified = setOf(SignupKind.Email)).formRows()

        assertThat(rows.firstToFix(texts(phone = "5551234567"))).isNull()
        assertThat(rows.firstToFix(texts())?.kind).isEqualTo(SignupKind.Phone)
    }

    @Test
    fun `next - the next row that can be edited, none after the last or past a locked one`() {
        val rows = rowsOf(BOTH)
        val lockedPhone = draft(BOTH, verified = setOf(SignupKind.Phone)).formRows()

        assertThat(rows.nextEditableAfter(SignupKind.Email)?.kind).isEqualTo(SignupKind.Phone)
        assertThat(rows.nextEditableAfter(SignupKind.Phone)).isNull()
        assertThat(lockedPhone.nextEditableAfter(SignupKind.Email)).isNull()
    }

    @Test
    fun `focus - the row with a server error, else the one to fix, else the first that can be edited`() {
        val rows = rowsOf(BOTH)

        assertThat(rows.focusTarget(texts(email = ADDRESS, phone = "5551234567"), SignupKind.Phone)?.kind)
            .isEqualTo(SignupKind.Phone)
        assertThat(rows.focusTarget(texts(email = ADDRESS), errorKind = null)?.kind).isEqualTo(SignupKind.Phone)
        assertThat(rows.focusTarget(texts(email = ADDRESS, phone = "5551234567"), errorKind = null)?.kind)
            .isEqualTo(SignupKind.Email)
    }

    @Test
    fun `focus - never a verified row`() {
        val rows = draft(BOTH, verified = setOf(SignupKind.Email)).formRows()

        assertThat(rows.focusTarget(texts(phone = "5551234567"), SignupKind.Email)?.kind).isEqualTo(SignupKind.Phone)
    }

    @Test
    fun `focus - the screen the user came back from - is the one to change, not the first that can be edited`() {
        val rows = rowsOf(OPTIONAL_EMAIL)
        val typed = texts(phone = "5551234567")

        assertThat(rows.focusTarget(typed, errorKind = null)?.kind).isEqualTo(SignupKind.Email)
        assertThat(rows.focusTarget(typed, errorKind = null, returnedFrom = SignupKind.Phone)?.kind)
            .isEqualTo(SignupKind.Phone)
    }

    @Test
    fun `focus - a server error comes before the screen the user came back from`() {
        val rows = rowsOf(BOTH)
        val typed = texts(email = ADDRESS, phone = "5551234567")

        assertThat(rows.focusTarget(typed, errorKind = SignupKind.Email, returnedFrom = SignupKind.Phone)?.kind)
            .isEqualTo(SignupKind.Email)
    }

    @Test
    fun `focus - a verified row is never the one, even when the user came back from it`() {
        val rows = draft(BOTH, verified = setOf(SignupKind.Email)).formRows()
        val typed = texts(phone = "5551234567")

        assertThat(rows.focusTarget(typed, errorKind = null, returnedFrom = SignupKind.Email)?.kind)
            .isEqualTo(SignupKind.Phone)
    }

    private fun rowsOf(roles: SignupRoles) = draft(roles).formRows()

    private fun texts(email: String = "", phone: String = "") =
        mapOf(SignupKind.Email to email, SignupKind.Phone to phone)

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
        val OPTIONAL_PHONE = SignupRoles(listOf(SignupKind.Email), listOf(SignupKind.Phone))
        val OPTIONAL_EMAIL = SignupRoles(listOf(SignupKind.Phone), listOf(SignupKind.Email))
    }
}
