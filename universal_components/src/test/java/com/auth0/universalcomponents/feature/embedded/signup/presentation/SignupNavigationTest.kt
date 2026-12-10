package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Which way a screen change slides: forward when the depth grows, back when it shrinks. */
class SignupNavigationTest {

    @Test
    fun `one identifier - the form, the choice of how to get the code, the code, then the end - go deeper each time`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Phone)))

        val depths = listOf(
            SignupState.Loading,
            SignupState.Form(draft, entryKind = SignupKind.Phone),
            SignupState.Delivery(PHONE, CHALLENGE, draft),
            SignupState.Code(PHONE, CHALLENGE, PhoneDeliveryMethod.TEXT, draft),
            SignupState.Failed(SignupError.Network),
        ).map { it.navigationDepth }

        assertThat(depths).isInOrder()
        assertThat(depths.toSet()).hasSize(depths.size)
    }

    @Test
    fun `two identifiers - the second one's screens are deeper than the first one's code`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Email, SignupKind.Phone)))

        val emailCode = SignupState.Code(EMAIL, CHALLENGE, null, draft)
        val phoneChoice = SignupState.Delivery(PHONE, CHALLENGE, draft)
        val phoneCode = SignupState.Code(PHONE, CHALLENGE, PhoneDeliveryMethod.TEXT, draft)

        assertThat(emailCode.navigationDepth).isLessThan(phoneChoice.navigationDepth)
        assertThat(phoneChoice.navigationDepth).isLessThan(phoneCode.navigationDepth)
        assertThat(phoneCode.navigationDepth).isGreaterThan(SignupState.Form(draft).navigationDepth)
        assertThat(SignupState.Failed(SignupError.Network).navigationDepth).isGreaterThan(phoneCode.navigationDepth)
    }

    @Test
    fun `phone first - its code is shallower than the email's, which is sent second`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Phone), listOf(SignupKind.Email)))

        val phoneCode = SignupState.Code(PHONE, CHALLENGE, PhoneDeliveryMethod.TEXT, draft)
        val emailCode = SignupState.Code(EMAIL, CHALLENGE, null, draft)

        assertThat(phoneCode.navigationDepth).isLessThan(emailCode.navigationDepth)
    }

    @Test
    fun `an entry screen is named for its kind, so the next one is a new screen`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Email, SignupKind.Phone)))

        val emailEntry = SignupState.Form(draft, entryKind = SignupKind.Email)
        val phoneEntry = SignupState.Form(draft, entryKind = SignupKind.Phone)

        assertThat(emailEntry.transitionIdentity).isNotEqualTo(phoneEntry.transitionIdentity)
        assertThat(emailEntry.copy(isSubmitting = true).transitionIdentity).isEqualTo(emailEntry.transitionIdentity)
    }

    @Test
    fun `the form of several identifiers keeps one name whatever it holds`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Email, SignupKind.Phone)))

        val form = SignupState.Form(draft)

        assertThat(form.copy(isSubmitting = true).transitionIdentity).isEqualTo(form.transitionIdentity)
        assertThat(form.transitionIdentity).isNotEqualTo(SignupState.Form(draft, SignupKind.Email).transitionIdentity)
    }

    @Test
    fun `the password - comes after every identifier's code, and the end after it`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Email, SignupKind.Phone)))

        val password = password(draft)

        assertThat(password.navigationDepth)
            .isGreaterThan(SignupState.Code(PHONE, CHALLENGE, PhoneDeliveryMethod.TEXT, draft).navigationDepth)
        assertThat(password.navigationDepth).isLessThan(SignupState.Failed(SignupError.Network).navigationDepth)
    }

    @Test
    fun `the password screen keeps one name while it sends, and Try again draws the spinner instead`() {
        val password = password(draft(SignupRoles(listOf(SignupKind.Email))))
        val sending = password.copy(request = PasswordRequest(PasswordSending.CreateAccount))
        val retrying = password.copy(request = PasswordRequest(PasswordSending.CreateAccount, isRetry = true))

        assertThat(sending.transitionIdentity).isEqualTo(password.transitionIdentity)
        assertThat(retrying.transitionIdentity).isEqualTo(SignupState.Loading.transitionIdentity)
        assertThat(retrying.navigationDepth).isEqualTo(SignupState.Loading.navigationDepth)
    }

    @Test
    fun `the password screen - spins the button that sent the account`() {
        val password = password(draft(SignupRoles(listOf(SignupKind.Email))))

        fun spinning(sending: PasswordSending?) = password.copy(request = sending?.let(::PasswordRequest))
            .let { it.isCreating to it.isContinuingWithout }

        assertThat(spinning(null)).isEqualTo(false to false)
        assertThat(spinning(PasswordSending.CreateAccount)).isEqualTo(true to false)
        assertThat(spinning(PasswordSending.CreateAccountWithout)).isEqualTo(true to false)
        assertThat(spinning(PasswordSending.ContinueWithout)).isEqualTo(false to true)
    }

    @Test
    fun `the passkey - comes after the password, which it slides forward from, and the end after it`() {
        val draft = draft(SignupRoles(listOf(SignupKind.Email, SignupKind.Phone)))

        val passkey = SignupState.Passkey(draft)

        assertThat(passkey.navigationDepth).isGreaterThan(password(draft).navigationDepth)
        assertThat(passkey.navigationDepth).isLessThan(SignupState.Failed(SignupError.Network).navigationDepth)
    }

    @Test
    fun `the passkey screen keeps one name while it sends, and is not the password screen`() {
        val passkey = SignupState.Passkey(draft(SignupRoles(listOf(SignupKind.Email))))

        val sending = passkey.copy(sending = PasskeySending.Sheet)
        val failed = passkey.copy(error = SignupError.PasskeyNotCreated)

        assertThat(sending.transitionIdentity).isEqualTo(passkey.transitionIdentity)
        assertThat(failed.transitionIdentity).isEqualTo(passkey.transitionIdentity)
        assertThat(passkey.transitionIdentity).isNotEqualTo(password(passkey.draft).transitionIdentity)
    }

    @Test
    fun `the passkey screen - spins the button that was tapped`() {
        val passkey = SignupState.Passkey(draft(SignupRoles(listOf(SignupKind.Email))))

        fun spinning(sending: PasskeySending?) = passkey.copy(sending = sending)
            .let { it.isCreating to it.isContinuingWithout }

        assertThat(spinning(null)).isEqualTo(false to false)
        assertThat(spinning(PasskeySending.Sheet)).isEqualTo(true to false)
        assertThat(spinning(PasskeySending.Account)).isEqualTo(true to false)
        assertThat(spinning(PasskeySending.ContinueWithout)).isEqualTo(false to true)
    }

    private fun password(draft: SignupDraft) = SignupState.Password(draft, rules = emptyList(), isRequired = true)

    private fun draft(roles: SignupRoles) = SignupDraft(roles, SignupNext.AskFor(roles.all))

    private companion object {
        val EMAIL = SignupIdentifier(SignupKind.Email, "jane@example.com")
        val PHONE = SignupIdentifier(SignupKind.Phone, "+15551234567")
        val CHALLENGE = SignupChallenge(index = 1)
    }
}
