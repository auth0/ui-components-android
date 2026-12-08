package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.data.embeddedauth.passwordPolicy
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.PasswordPolicy
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

/**
 * A sign-up whose account takes a password: once every identifier is verified the password screen comes, and the
 * account is created with what is typed there, or without one when it is optional.
 */
class SignupPasswordTest {

    private val reducer = SignupReducer()

    // region getting there

    @Test
    fun `the email verified and a password taken - the password screen, with nothing sent`() {
        val journey = Journey().open(EMAIL_ONLY).submit(EMAIL).emailCodeSent()

        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD))

        val screen = journey.state as SignupState.Password
        assertThat(screen.rules).isEqualTo(REQUIRED_PASSWORD.rules)
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.draft.account).isEqualTo(EMAIL)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Verify(CODE))
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    @Test
    fun `no password taken - the account is created as before, with none`() {
        val journey = Journey().open(EMAIL_ONLY).submit(EMAIL).emailCodeSent()

        journey.verify(SignupNext.ReadyToCreate())

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `two identifiers - the password comes after both, and says the second was verified`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD))

        assertThat(journey.state).isInstanceOf(SignupState.Password::class.java)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.Verified(SignupKind.Phone))
        assertThat(journey.requests).doesNotContain(SignupCommand.CreateAccount())
    }

    @Test
    fun `an optional phone typed - is verified before the password`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL).submit(EMAIL, PHONE).emailCodeSent()

        journey.verify(
            SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone), password = REQUIRED_PASSWORD),
        )

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(PHONE))
    }

    @Test
    fun `an optional phone left empty - the password comes right after the email, and says it was verified`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL)
            .submit(EMAIL, SignupIdentifier(SignupKind.Phone, ""))
            .emailCodeSent()

        journey.verify(
            SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone), password = REQUIRED_PASSWORD),
        )

        assertThat(journey.state).isInstanceOf(SignupState.Password::class.java)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    @Test
    fun `an optional phone typed - each code says it was verified, and the account says nothing more`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(
            SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone), password = REQUIRED_PASSWORD),
        )
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))
        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD))

        journey.intent(SignupIntent.SubmitPassword(GOOD))
        journey.outcome(SignupOutcome.AccountCreated(mockk()))

        assertThat(journey.effects.filterIsInstance<SignupEffect.Verified>()).containsExactly(
            SignupEffect.Verified(SignupKind.Email),
            SignupEffect.Verified(SignupKind.Phone),
        ).inOrder()
        assertThat(journey.effects.last()).isInstanceOf(SignupEffect.AccountCreated::class.java)
    }

    @Test
    fun `a phone sign-up - the password comes after the phone's code, for the phone`() {
        val journey = Journey().open(PHONE_ONLY).submit(PHONE)
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD))

        val screen = journey.state as SignupState.Password
        assertThat(screen.draft.account).isEqualTo(PHONE)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Phone))
    }

    @Test
    fun `a password wanted though none was listed - asked for with no rules, after the code, and no request`() {
        val journey = Journey().open(EMAIL_ONLY).submit(EMAIL).emailCodeSent().verify(SignupNext.ReadyToCreate())
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        val screen = journey.state as SignupState.Password
        assertThat(screen.rules).isEmpty()
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.error).isNull()
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
        journey.intent(SignupIntent.SubmitPassword("a"))
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount("a"))
    }

    @Test
    fun `a password wanted though none was listed, from the form or after try again - asked for with no rules`() {
        // The optional phone cleared after Edit: Continue creates the account.
        val fromForm = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL).submit(EMAIL, PHONE).emailCodeSent()
        fromForm.verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone)))
        fromForm.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        fromForm.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))
        fromForm.intent(SignupIntent.Back)
        fromForm.submit(EMAIL, SignupIdentifier(SignupKind.Phone, ""))
        assertThat(fromForm.state).isInstanceOf(SignupState.Creating::class.java)
        val afterTryAgain = Journey().open(EMAIL_ONLY).submit(EMAIL).emailCodeSent().verify(SignupNext.ReadyToCreate())
        afterTryAgain.outcome(SignupOutcome.CreateFailed(SignupError.Network))
        afterTryAgain.intent(SignupIntent.Retry)
        assertThat(afterTryAgain.state).isInstanceOf(SignupState.Creating::class.java)

        listOf(fromForm, afterTryAgain).forEach { journey ->
            journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

            val screen = journey.state as SignupState.Password
            assertThat(screen.rules).isEmpty()
            assertThat(screen.isRequired).isTrue()
            assertThat(screen.draft.account).isEqualTo(EMAIL)
        }
    }

    @Test
    fun `a password refused though none was sent, after the code or after try again - ends the sign-up`() {
        val afterCode = Journey().open(EMAIL_ONLY).submit(EMAIL).emailCodeSent().verify(SignupNext.ReadyToCreate())
        val afterTryAgain = Journey().open(EMAIL_ONLY).submit(EMAIL).emailCodeSent().verify(SignupNext.ReadyToCreate())
        afterTryAgain.outcome(SignupOutcome.CreateFailed(SignupError.Network))
        afterTryAgain.intent(SignupIntent.Retry)

        listOf(afterCode, afterTryAgain).forEach { journey ->
            journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordNotAccepted))

            assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
        }
    }

    // endregion

    // region on the screen

    @Test
    fun `create account - with a password that meets every rule - creates the account with it`() {
        val journey = journeyAtPassword()

        journey.intent(SignupIntent.SubmitPassword(GOOD))
        assertThat((journey.state as SignupState.Password).sending).isEqualTo(PasswordSending.CreateAccount)
        journey.outcome(SignupOutcome.AccountCreated(mockk<Credentials>()))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount(GOOD))
        assertThat(journey.state).isEqualTo(SignupState.Authenticated)
        assertThat(journey.effects.last()).isInstanceOf(SignupEffect.AccountCreated::class.java)
    }

    @Test
    fun `create account - a password that misses a rule, or while one is on its way - is dropped`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword("short1"))
        journey.intent(SignupIntent.SubmitPassword("nodigitshere"))
        journey.intent(SignupIntent.SubmitPassword(""))
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Verify(CODE))

        journey.intent(SignupIntent.SubmitPassword(GOOD))
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        assertThat(journey.requests.count { it is SignupCommand.CreateAccount }).isEqualTo(1)
    }

    @Test
    fun `continue without password - only while one is optional, and it is the one that spins`() {
        val required = journeyAtPassword()
        required.intent(SignupIntent.ContinueWithoutPassword)
        assertThat(required.requests.last()).isEqualTo(SignupCommand.Verify(CODE))

        val optional = journeyAtPassword(OPTIONAL_PASSWORD)
        optional.intent(SignupIntent.ContinueWithoutPassword)

        assertThat(optional.requests.last()).isEqualTo(SignupCommand.CreateAccount())
        assertThat((optional.state as SignupState.Password).sending).isEqualTo(PasswordSending.ContinueWithout)
        assertThat(optional.state.isBusy).isTrue()
    }

    // endregion

    // region back

    @Test
    fun `back - the entry, and the same value there returns to the password screen with nothing sent`() {
        val journey = journeyAtPassword()
        val screen = journey.state
        val sent = journey.requests.size

        journey.intent(SignupIntent.Back)
        val entry = journey.state as SignupState.Form
        assertThat(entry.entryKind).isEqualTo(SignupKind.Email)
        assertThat(entry.keepsPassword).isFalse()
        journey.submit(SignupIdentifier(SignupKind.Email, " JANE@example.com "))

        assertThat(journey.state).isEqualTo(screen)
        assertThat(journey.requests).hasSize(sent)
        assertThat(journey.effects.last()).isNotEqualTo(SignupEffect.Exit)
    }

    @Test
    fun `back - another value there goes to a new sign-up, as the verified one's code is spent`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.Back)

        journey.submit(OTHER_EMAIL)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(OTHER_EMAIL, startsOver = true))
        val form = journey.state as SignupState.Form
        assertThat(form.draft.verified).isEmpty()
        assertThat(form.leftScreen).isNull()
        journey.outcome(SignupOutcome.Identified(OTHER_EMAIL, EMAIL_CHALLENGE))
        journey.outcome(SignupOutcome.CodeSent(OTHER_EMAIL, EMAIL_CHALLENGE, delivery = null))
        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(OTHER_EMAIL)
    }

    @Test
    fun `back - waits while the account is on its way`() {
        val busy = journeyAtPassword().apply { intent(SignupIntent.SubmitPassword(GOOD)) }

        val update = reducer.handleIntent(busy.state, SignupIntent.Back)

        assertThat(update.state).isEqualTo(busy.state)
        assertThat(update.effect).isNull()
    }

    @Test
    fun `back with two identifiers - the form, whose Continue returns to the password screen`() {
        val journey = journeyAtPasswordAfterEmail(phone = SignupIdentifier(SignupKind.Phone, ""))
        val screen = journey.state
        val sent = journey.requests.size

        journey.intent(SignupIntent.Back)
        val form = journey.state as SignupState.Form
        assertThat(form.entryKind).isNull()
        journey.submit(EMAIL)

        assertThat(journey.state).isEqualTo(screen)
        assertThat(journey.requests).hasSize(sent)
    }

    @Test
    fun `back with two identifiers - an optional phone added is verified before the password comes again`() {
        val journey = journeyAtPasswordAfterEmail(phone = SignupIdentifier(SignupKind.Phone, ""))
        journey.intent(SignupIntent.Back)

        journey.submit(EMAIL, PHONE)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(PHONE))
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))
        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD))
        assertThat(journey.state).isInstanceOf(SignupState.Password::class.java)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.Verified(SignupKind.Phone))
    }

    @Test
    fun `back after the server wanted a password - Continue returns to it still required`() {
        val journey = journeyAtPassword(OPTIONAL_PASSWORD)
        journey.intent(SignupIntent.ContinueWithoutPassword)
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        journey.intent(SignupIntent.Back)
        journey.submit(EMAIL)

        assertThat((journey.state as SignupState.Password).isRequired).isTrue()
    }

    // endregion

    // region refused

    @Test
    fun `the policy refuses it - stays with the message, and another try goes out`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        journey.outcome(SignupOutcome.CreateFailed(SignupError.InvalidPassword))

        val screen = journey.state as SignupState.Password
        assertThat(screen.error).isEqualTo(SignupError.InvalidPassword)
        assertThat(screen.isSubmitting).isFalse()
        journey.intent(SignupIntent.SubmitPassword(OTHER))
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount(OTHER))
        assertThat((journey.state as SignupState.Password).error).isNull()
    }

    @Test
    fun `the server wants a password after all - it becomes required, and going on without one is dropped`() {
        val journey = journeyAtPassword(OPTIONAL_PASSWORD)
        journey.intent(SignupIntent.ContinueWithoutPassword)

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        val screen = journey.state as SignupState.Password
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.error).isEqualTo(SignupError.PasswordRequired)
        assertThat(screen.draft.needsPassword).isTrue()
        journey.intent(SignupIntent.ContinueWithoutPassword)
        assertThat(journey.requests.count { it is SignupCommand.CreateAccount }).isEqualTo(1)
    }

    @Test
    fun `a password the connection doesn't take - sent again once without it, Create account still spinning`() {
        val journey = journeyAtPassword(OPTIONAL_PASSWORD)
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordNotAccepted))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
        assertThat((journey.state as SignupState.Password).sending).isEqualTo(PasswordSending.CreateAccountWithout)
        journey.outcome(SignupOutcome.AccountCreated(mockk<Credentials>()))
        assertThat(journey.state).isEqualTo(SignupState.Authenticated)
    }

    @Test
    fun `a password the connection doesn't take, twice or with none sent - ends the sign-up`() {
        val twice = journeyAtPassword().apply { intent(SignupIntent.SubmitPassword(GOOD)) }
        twice.outcome(SignupOutcome.CreateFailed(SignupError.PasswordNotAccepted))
        twice.outcome(SignupOutcome.CreateFailed(SignupError.PasswordNotAccepted))
        val withoutOne = journeyAtPassword(OPTIONAL_PASSWORD).apply { intent(SignupIntent.ContinueWithoutPassword) }
        withoutOne.outcome(SignupOutcome.CreateFailed(SignupError.PasswordNotAccepted))

        listOf(twice, withoutOne).forEach { journey ->
            assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
        }
        assertThat(twice.requests.count { it is SignupCommand.CreateAccount }).isEqualTo(2)
    }

    @Test
    fun `sent again without the password, which the account needs - the password becomes required`() {
        val journey = journeyAtPassword(OPTIONAL_PASSWORD)
        journey.intent(SignupIntent.SubmitPassword(GOOD))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordNotAccepted))

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        val screen = journey.state as SignupState.Password
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.error).isEqualTo(SignupError.PasswordRequired)
    }

    @Test
    fun `a lost connection - Try again sends the same password again, full screen`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))
        val failed = journey.state as SignupState.Failed
        assertThat(failed.retry).isInstanceOf(SignupRetry.ResendPassword::class.java)
        assertThat(failed.keepsPassword).isTrue()
        journey.intent(SignupIntent.Retry)

        val screen = journey.state as SignupState.Password
        assertThat(screen.isRetrying).isTrue()
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount(GOOD))
        assertThat(journey.requests.count { it is SignupCommand.CreateAccount }).isEqualTo(2)
    }

    @Test
    fun `a lost connection, then a refusal on Try again - back on the password screen with the message`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))
        journey.intent(SignupIntent.Retry)

        journey.outcome(SignupOutcome.CreateFailed(SignupError.InvalidPassword))

        val screen = journey.state as SignupState.Password
        assertThat(screen.isRetrying).isFalse()
        assertThat(screen.isSubmitting).isFalse()
        assertThat(screen.error).isEqualTo(SignupError.InvalidPassword)
    }

    @Test
    fun `a lost connection on the account sent again without the password - Try again sends it without`() {
        val journey = journeyAtPassword(OPTIONAL_PASSWORD)
        journey.intent(SignupIntent.SubmitPassword(GOOD))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordNotAccepted))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))

        journey.intent(SignupIntent.Retry)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `left while the account is on its way - the password is dropped, and the next visit starts over`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        journey.intent(SignupIntent.Leave)

        assertThat(journey.state).isEqualTo(SignupState.Idle)
        assertThat(journey.state.keepsPassword).isFalse()
        assertThat(journey.requests.count { it is SignupCommand.CreateAccount }).isEqualTo(1)
    }

    @Test
    fun `a password found in a data breach - ends the sign-up, and the password is not kept`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordLeaked))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.PasswordLeaked))
        assertThat(journey.state.keepsPassword).isFalse()
    }

    @Test
    fun `an answer for an account the screen isn't waiting for - is dropped`() {
        val journey = journeyAtPassword()
        val shown = journey.state

        journey.outcome(SignupOutcome.AccountCreated(mockk<Credentials>()))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.InvalidPassword))

        assertThat(journey.state).isEqualTo(shown)
    }

    // endregion

    @Test
    fun `the typed password is kept only on the password screen, or an error screen that sends it again`() {
        val screen = journeyAtPassword().state as SignupState.Password
        val resend = SignupRetry.ResendPassword(screen, PasswordRequest(PasswordSending.CreateAccount, GOOD))

        assertThat(screen.keepsPassword).isTrue()
        assertThat(SignupState.Failed(SignupError.Network, resend).keepsPassword).isTrue()
        assertThat(SignupState.Failed(SignupError.Network, SignupRetry.ReturnTo(screen)).keepsPassword).isFalse()
        val createAgain = SignupRetry.CreateAccount(screen.draft)
        assertThat(SignupState.Failed(SignupError.Network, createAgain).keepsPassword).isFalse()
        assertThat(SignupState.Authenticated.keepsPassword).isFalse()
        assertThat(SignupState.Idle.keepsPassword).isFalse()
    }

    @Test
    fun `the password - is never written out, nor anything that holds it`() {
        val request = PasswordRequest(PasswordSending.CreateAccount, GOOD)
        val screen = (journeyAtPassword().state as SignupState.Password).copy(request = request)
        val failed = SignupState.Failed(SignupError.Network, SignupRetry.ResendPassword(screen, request))

        listOf(
            request,
            SignupIntent.SubmitPassword(GOOD),
            SignupCommand.CreateAccount(GOOD),
            screen,
            failed.retry,
            failed,
            SignupUpdate(screen, listOf(SignupCommand.CreateAccount(GOOD))),
        ).forEach { assertThat(it.toString()).doesNotContain(GOOD) }
    }

    private fun journeyAtPasswordAfterEmail(phone: SignupIdentifier) =
        Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL).submit(EMAIL, phone).emailCodeSent()
            .verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone), password = REQUIRED_PASSWORD))

    private fun journeyAtPassword(password: PasswordPolicy = REQUIRED_PASSWORD) =
        Journey().open(EMAIL_ONLY).submit(EMAIL).emailCodeSent()
            .verify(SignupNext.ReadyToCreate(password = password))

    private inner class Journey(var state: SignupState = SignupState.Idle) {
        private val commands = mutableListOf<SignupCommand>()

        val effects = mutableListOf<SignupEffect>()

        val requests: List<SignupCommand>
            get() = commands.filter { it != SignupCommand.CountDownResend && it != SignupCommand.CancelWork }

        fun open(roles: SignupRoles) = apply {
            intent(SignupIntent.Start)
            outcome(SignupOutcome.Opened(roles, SignupNext.AskFor(roles.all)))
        }

        fun submit(vararg identifiers: SignupIdentifier) = apply {
            intent(SignupIntent.SubmitForm(identifiers.toList()))
        }

        fun emailCodeSent() = apply {
            outcome(SignupOutcome.Identified(EMAIL, EMAIL_CHALLENGE))
            outcome(SignupOutcome.CodeSent(EMAIL, EMAIL_CHALLENGE, delivery = null))
        }

        fun verify(next: SignupNext) = apply {
            intent(SignupIntent.SubmitCode(CODE))
            outcome(SignupOutcome.Verified(SignupProgress.Continue(next)))
        }

        fun intent(intent: SignupIntent) = record(reducer.handleIntent(state, intent))

        fun outcome(outcome: SignupOutcome) = record(reducer.handleOutcome(state, outcome))

        private fun record(update: SignupUpdate) {
            state = update.state
            commands += update.commands
            update.effect?.let(effects::add)
        }
    }

    private companion object {
        const val CODE = "123456"
        const val GOOD = "sunrise42"
        const val OTHER = "moonrise77"
        val EMAIL = SignupIdentifier(SignupKind.Email, "jane@example.com")
        val OTHER_EMAIL = SignupIdentifier(SignupKind.Email, "john@example.com")
        val PHONE = SignupIdentifier(SignupKind.Phone, "+15551234567")
        val EMAIL_ONLY = SignupRoles(listOf(SignupKind.Email))
        val PHONE_ONLY = SignupRoles(listOf(SignupKind.Phone))
        val BOTH_REQUIRED = SignupRoles(listOf(SignupKind.Email, SignupKind.Phone))
        val EMAIL_REQUIRED_PHONE_OPTIONAL = SignupRoles(listOf(SignupKind.Email), listOf(SignupKind.Phone))
        val EMAIL_CHALLENGE = SignupChallenge(index = 0)
        val PHONE_TEXT_ONLY = SignupChallenge(1, "+1******4567", listOf(PhoneDeliveryMethod.TEXT))
        val REQUIRED_PASSWORD = passwordPolicy(required = true)
        val OPTIONAL_PASSWORD = passwordPolicy(required = false)
    }
}
