package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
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
 * A sign-up that asks for more than one identifier: all are typed on one form, sent one at a time, the next by itself
 * once the one before is verified. Back and Edit never send anything. The journeys replay the PRD's request sequences.
 */
class SignupFlowControlTest {

    private val reducer = SignupReducer()

    // region journeys

    @Test
    fun `both required - each is sent in turn and the account is created`() {
        val journey = Journey().open(BOTH_REQUIRED)

        journey.submit(EMAIL, PHONE)
        journey.emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        // The phone typed on the form goes by itself; the spinner stays on Verify.
        assertThat((journey.state as SignupState.Code).phase).isEqualTo(CodePhase.SendingNext)

        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))
        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(PHONE)

        journey.verify(SignupNext.ReadyToCreate())
        journey.outcome(SignupOutcome.AccountCreated(mockk<Credentials>()))

        assertThat(journey.state).isEqualTo(SignupState.Authenticated)
        assertThat(journey.requests).containsExactly(
            SignupCommand.Open,
            SignupCommand.Identify(EMAIL),
            SignupCommand.SendCode(EMAIL, EMAIL_CHALLENGE, delivery = null),
            SignupCommand.Verify(CODE),
            SignupCommand.Identify(PHONE),
            SignupCommand.SendCode(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT),
            SignupCommand.Verify(CODE),
            SignupCommand.CreateAccount,
        ).inOrder()
    }

    @Test
    fun `both required - a number that takes a text or a call - asks how before its code goes out`() {
        val journey = Journey().open(BOTH_REQUIRED)
        journey.submit(EMAIL, PHONE)
        journey.emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))

        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_BOTH_WAYS))

        val delivery = journey.state as SignupState.Delivery
        assertThat(delivery.identifier).isEqualTo(PHONE)
        assertThat(delivery.draft.verified).containsExactly(SignupKind.Email)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(PHONE))
    }

    @Test
    fun `optional phone typed - it is verified before the account is created`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL)
        journey.submit(EMAIL, PHONE)
        journey.emailCodeSent()

        journey.verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone)))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(PHONE))
        assertThat(journey.requests).doesNotContain(SignupCommand.CreateAccount)
    }

    @Test
    fun `optional phone left empty - the account is created right after the email`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL)
        journey.submit(EMAIL, SignupIdentifier(SignupKind.Phone, ""))
        journey.emailCodeSent()

        journey.verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone)))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
        assertThat(journey.requests).doesNotContain(SignupCommand.Identify(PHONE))
    }

    @Test
    fun `a held value the server no longer takes - is left out and the account is created`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL)
        journey.submit(EMAIL, PHONE)
        journey.emailCodeSent()

        journey.verify(SignupNext.ReadyToCreate())

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
    }

    @Test
    fun `a required phone and an optional email - the phone is sent first`() {
        val journey = Journey().open(PHONE_REQUIRED_EMAIL_OPTIONAL)

        journey.submit(EMAIL, PHONE)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(PHONE))
    }

    // endregion

    // region the form

    @Test
    fun `submit - a required value missing, or while one is on its way - is dropped`() {
        val form = Journey().open(BOTH_REQUIRED).state
        val sending = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).state

        assertThat(reducer.handleIntent(form, SignupIntent.SubmitForm(listOf(EMAIL))).commands).isEmpty()
        assertThat(reducer.handleIntent(sending, SignupIntent.SubmitForm(listOf(EMAIL, PHONE))).commands).isEmpty()
    }

    @Test
    fun `the first rejected - the form shows the error, and the second stays typed`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE)

        journey.outcome(SignupOutcome.RequestFailed(SignupError.InvalidEmail))

        val form = journey.state as SignupState.Form
        assertThat(form.error).isEqualTo(SignupFieldError(SignupKind.Email, SignupError.InvalidEmail))
        assertThat(form.draft.valueOf(SignupKind.Phone)).isEqualTo(NUMBER)
    }

    // endregion

    // region edit and back

    @Test
    fun `back from the first code - the form, with both typed, and nothing sent`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        val sent = journey.requests.size

        journey.intent(SignupIntent.Back)

        val form = journey.state as SignupState.Form
        assertThat(form.draft.typed).containsExactly(EMAIL, PHONE).inOrder()
        assertThat(form.leftScreen).isInstanceOf(SignupLeftScreen.Code::class.java)
        assertThat(journey.requests).hasSize(sent)
    }

    @Test
    fun `edit and continue unchanged - back to the same code screen, with a fresh wait and nothing sent`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.intent(SignupIntent.Back)
        val sent = journey.requests.size

        val update = journey.intent(SignupIntent.SubmitForm(listOf(EMAIL.copy(value = " JANE@example.com "), PHONE)))

        val code = journey.state as SignupState.Code
        assertThat(code.identifier).isEqualTo(EMAIL)
        assertThat(code.resendSecondsLeft).isEqualTo(RESEND_WAIT_SECONDS)
        assertThat(update.commands).containsExactly(SignupCommand.CountDownResend)
        assertThat(journey.requests).hasSize(sent)
    }

    @Test
    fun `edit only the phone - back to the email code, and the new phone goes after it`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.intent(SignupIntent.Back)
        val newPhone = SignupIdentifier(SignupKind.Phone, "+15550000000")

        journey.submit(EMAIL, newPhone)
        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(EMAIL)
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(newPhone))
    }

    @Test
    fun `edit the email - the new one is sent, and the old code is no longer returned to`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.intent(SignupIntent.Back)
        val fixed = SignupIdentifier(SignupKind.Email, "jane.doe@example.com")

        journey.submit(fixed, PHONE)
        journey.outcome(SignupOutcome.Identified(fixed, EMAIL_CHALLENGE))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.SendCode(fixed, EMAIL_CHALLENGE, delivery = null))
        assertThat((journey.state as SignupState.Form).leftScreen).isNull()
    }

    @Test
    fun `edit from the second code - the verified email stays and is never sent again`() {
        val journey = journeyAtPhoneCode()
        journey.intent(SignupIntent.Back)
        val form = journey.state as SignupState.Form
        assertThat(form.draft.verified).containsExactly(SignupKind.Email)
        val newPhone = SignupIdentifier(SignupKind.Phone, "+15550000000")

        journey.submit(SignupIdentifier(SignupKind.Email, "other@example.com"), newPhone)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(newPhone))
        assertThat((journey.state as SignupState.Form).draft.valueOf(SignupKind.Email)).isEqualTo(ADDRESS)
    }

    @Test
    fun `edit from how to get the code, unchanged - back to that screen`() {
        val journey = Journey().open(BOTH_REQUIRED)
        journey.submit(EMAIL, PHONE).emailCodeSent().verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_BOTH_WAYS))
        journey.intent(SignupIntent.Back)

        journey.submit(EMAIL, PHONE)

        assertThat(journey.state).isInstanceOf(SignupState.Delivery::class.java)
    }

    @Test
    fun `one identifier - edit and continue unchanged - sends it again`() {
        val journey = Journey().open(SignupRoles(listOf(SignupKind.Email)), SignupNext.AskFor(listOf(SignupKind.Email)))
        journey.submit(EMAIL).emailCodeSent()
        journey.intent(SignupIntent.Back)

        journey.submit(EMAIL)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(EMAIL))
    }

    @Test
    fun `an edit the server turned down - the old code is gone, so the old value is sent again`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.intent(SignupIntent.Back)
        journey.submit(SignupIdentifier(SignupKind.Email, "bad@"), PHONE)
        journey.outcome(SignupOutcome.RequestFailed(SignupError.InvalidEmail))

        journey.submit(EMAIL, PHONE)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(EMAIL))
    }

    @Test
    fun `an edit that never reached the server - try again keeps the code to return to`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.intent(SignupIntent.Back)
        journey.submit(SignupIdentifier(SignupKind.Email, "jane.doe@example.com"), PHONE)
        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        journey.intent(SignupIntent.Retry)

        journey.submit(EMAIL, PHONE)

        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(EMAIL)
    }

    @Test
    fun `an edit the server failed on - the old code may be gone, so it isn't returned to`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.intent(SignupIntent.Back)
        journey.submit(SignupIdentifier(SignupKind.Email, "jane.doe@example.com"), PHONE)

        journey.outcome(SignupOutcome.RequestFailed(SignupError.ServerError))
        journey.intent(SignupIntent.Retry)

        assertThat((journey.state as SignupState.Form).leftScreen).isNull()
    }

    @Test
    fun `an expired code left by edit - comes back expired, with a new code open at once`() {
        val journey = Journey().open(PHONE_REQUIRED_EMAIL_OPTIONAL).submit(PHONE)
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))
        journey.intent(SignupIntent.SubmitCode(CODE))
        journey.outcome(SignupOutcome.RequestFailed(SignupError.CodeExpired))
        journey.intent(SignupIntent.Back)

        journey.submit(PHONE)

        val code = journey.state as SignupState.Code
        assertThat(code.isExpired).isTrue()
        assertThat(code.resendSecondsLeft).isEqualTo(0)
    }

    @Test
    fun `back from the form - leaves sign-up, even with an identifier verified`() {
        val journey = journeyAtPhoneCode()
        journey.intent(SignupIntent.Back)

        val update = journey.intent(SignupIntent.Back)

        assertThat(update.effect).isEqualTo(SignupEffect.Exit)
    }

    @Test
    fun `back and edit never send anything, from any screen of the journey`() {
        val journey = Journey().open(BOTH_REQUIRED)
        val screens = mutableListOf(journey.state)
        journey.submit(EMAIL, PHONE).emailCodeSent()
        screens += journey.state
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        screens += journey.state
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_BOTH_WAYS))
        screens += journey.state

        screens.forEach { screen ->
            var state = screen
            repeat(times = 3) {
                val update = reducer.handleIntent(state, SignupIntent.Back)
                assertThat(update.commands).isEmpty()
                state = update.state
            }
        }
    }

    // endregion

    // region sending the next one

    @Test
    fun `the held one is turned down - the form shows its error, the first stays verified`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.InvalidPhone))

        val form = journey.state as SignupState.Form
        assertThat(form.error).isEqualTo(SignupFieldError(SignupKind.Phone, SignupError.InvalidPhone))
        assertThat(form.draft.verified).containsExactly(SignupKind.Email)
    }

    @Test
    fun `the connection drops sending the held one - try again sends it again, not the form`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        assertThat((journey.state as SignupState.Failed).skip).isNull()

        journey.intent(SignupIntent.Retry)

        assertThat((journey.state as SignupState.Code).phase).isEqualTo(CodePhase.SendingNext)
        assertThat(journey.requests.takeLast(2))
            .containsExactly(SignupCommand.Identify(PHONE), SignupCommand.Identify(PHONE))
    }

    @Test
    fun `the connection drops sending the held one - the verified code's resend never opens, so no wait is lost`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        val failed = journey.state

        // Nothing waits behind the error screen: the verified code is never shown ready again.
        val ticked = reducer.handleSecondsPassed(failed, seconds = 1)
        assertThat(ticked.state).isEqualTo(failed)
        assertThat(ticked.commands).isEmpty()

        // After Try again the next identifier is on its way, so the old code's Resend can't be pressed.
        journey.intent(SignupIntent.Retry)
        val sending = journey.state
        assertThat(journey.intent(SignupIntent.Resend).state).isEqualTo(sending)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(PHONE))
    }

    @Test
    fun `the sign-up ends while the held one is sent - only start over follows`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone)))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.TooManyAttempts))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.TooManyAttempts))
    }

    @Test
    fun `a wrong second code - the first stays verified`() {
        val journey = journeyAtPhoneCode()
        journey.intent(SignupIntent.SubmitCode(CODE))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.InvalidCode))

        val code = journey.state as SignupState.Code
        assertThat(code.error).isEqualTo(SignupError.InvalidCode)
        assertThat(code.draft.verified).containsExactly(SignupKind.Email)
    }

    @Test
    fun `the server asks again for the email just verified - its own entry screen, filled in, nothing sent`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()

        journey.verify(SignupNext.AskFor(listOf(SignupKind.Email)))

        val form = journey.state as SignupState.Form
        assertThat(form.entryKind).isEqualTo(SignupKind.Email)
        assertThat(form.draft.valueOf(SignupKind.Email)).isEqualTo(ADDRESS)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Verify(CODE))
        assertThat(reducer.handleIntent(form, SignupIntent.Back).effect).isEqualTo(SignupEffect.Exit)
    }

    @Test
    fun `continue on that entry screen - sends the email, and the typed phone still goes after it`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Email)))

        journey.submit(EMAIL)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(EMAIL))
        journey.emailCodeSent().verify(SignupNext.AskFor(listOf(SignupKind.Phone)))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(PHONE))
    }

    @Test
    fun `one phone required and then an email asked for - back from the email code returns to the email`() {
        val journey = Journey().open(SignupRoles(listOf(SignupKind.Phone))).submit(PHONE)
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Email)))
        journey.submit(EMAIL).emailCodeSent()

        journey.intent(SignupIntent.Back)

        val form = journey.state as SignupState.Form
        assertThat(form.entryKind).isEqualTo(SignupKind.Email)
        assertThat(form.draft.valueOf(SignupKind.Email)).isEqualTo(ADDRESS)
        journey.submit(EMAIL)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(EMAIL))
    }

    @Test
    fun `the server still lists a verified identifier - it stays verified and is not sent again`() {
        val journey = journeyAtPhoneCode()

        journey.verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Email)))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
        assertThat(journey.requests.count { it == SignupCommand.Identify(EMAIL) }).isEqualTo(1)
    }

    @Test
    fun `nothing left to send, but the server can't create the account yet - continue does nothing`() {
        val draft = SignupDraft(
            EMAIL_REQUIRED_PHONE_OPTIONAL,
            SignupNext.AskFor(listOf(SignupKind.Email)),
            typed = listOf(EMAIL),
            verified = setOf(SignupKind.Email),
        )

        val update = reducer.handleIntent(SignupState.Form(draft), SignupIntent.SubmitForm(listOf(EMAIL)))

        assertThat(update.commands).isEmpty()
    }

    @Test
    fun `the second code expires - the sign-up ends, since a new code would lose the first`() {
        val journey = journeyAtPhoneCode()
        journey.intent(SignupIntent.SubmitCode(CODE))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.CodeExpired))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.CodeExpired))
    }

    // endregion

    // region skipping the optional one

    @Test
    fun `skip on the optional code screen - the account is created without it`() {
        val journey = journeyAtPhoneCode(EMAIL_REQUIRED_PHONE_OPTIONAL)

        journey.intent(SignupIntent.Skip)

        assertThat(journey.state).isEqualTo(SignupState.Creating)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
    }

    @Test
    fun `skip on a required code, or with one identifier - is ignored`() {
        val required = journeyAtPhoneCode().state
        val single = Journey().open(SignupRoles(listOf(SignupKind.Email)), SignupNext.AskFor(listOf(SignupKind.Email)))
            .submit(EMAIL).emailCodeSent().state

        listOf(required, single).forEach { state ->
            assertThat(reducer.handleIntent(state, SignupIntent.Skip).state).isEqualTo(state)
        }
    }

    @Test
    fun `the optional value cleared after edit - continue creates the account`() {
        val journey = journeyAtPhoneCode(EMAIL_REQUIRED_PHONE_OPTIONAL)
        journey.intent(SignupIntent.Back)

        journey.submit(EMAIL, SignupIdentifier(SignupKind.Phone, ""))

        assertThat(journey.state).isEqualTo(SignupState.Creating)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
    }

    @Test
    fun `a lost connection on the optional one - offers to go on without it`() {
        val journey = journeyAtPhoneCode(EMAIL_REQUIRED_PHONE_OPTIONAL)
        journey.intent(SignupIntent.SubmitCode(CODE))
        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        assertThat((journey.state as SignupState.Failed).skip).isEqualTo(SignupKind.Phone)

        journey.intent(SignupIntent.Skip)

        assertThat(journey.state).isEqualTo(SignupState.Creating)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
    }

    @Test
    fun `going on without it - not for a required one, an ended sign-up, or a failed account`() {
        val required = journeyAtPhoneCode().apply {
            intent(SignupIntent.SubmitCode(CODE))
            outcome(SignupOutcome.RequestFailed(SignupError.Network))
        }
        val ended = journeyAtPhoneCode(EMAIL_REQUIRED_PHONE_OPTIONAL).apply {
            intent(SignupIntent.SubmitCode(CODE))
            outcome(SignupOutcome.RequestFailed(SignupError.TooManyWrongCodes))
        }
        val creating = journeyAtPhoneCode(EMAIL_REQUIRED_PHONE_OPTIONAL).apply {
            intent(SignupIntent.Skip)
            outcome(SignupOutcome.CreateFailed(SignupError.Network))
        }

        listOf(required, ended, creating).forEach { journey ->
            assertThat((journey.state as SignupState.Failed).skip).isNull()
        }
    }

    // endregion

    // region saying a code was accepted

    @Test
    fun `the first code leading to the typed phone - how to get its code says the email is verified`() {
        listOf(
            BOTH_REQUIRED to SignupNext.AskFor(listOf(SignupKind.Phone)),
            EMAIL_REQUIRED_PHONE_OPTIONAL to SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone)),
        ).forEach { (roles, next) ->
            val journey = Journey().open(roles).submit(EMAIL, PHONE).emailCodeSent()
            assertThat(journey.effects).isEmpty()

            journey.verify(next)
            journey.outcome(SignupOutcome.Identified(PHONE, PHONE_BOTH_WAYS))

            assertThat(journey.state).isInstanceOf(SignupState.Delivery::class.java)
            assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
        }
    }

    @Test
    fun `choosing how to get the code - is no new verification`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_BOTH_WAYS))

        journey.intent(SignupIntent.ChooseDelivery(PhoneDeliveryMethod.TEXT))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_BOTH_WAYS, PhoneDeliveryMethod.TEXT))

        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    @Test
    fun `a phone that takes only texts - its code screen says the email is verified, once the code is sent`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))

        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        assertThat(journey.effects).isEmpty()
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(PHONE)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    @Test
    fun `a required phone first - the email's code screen says the phone is verified`() {
        val journey = Journey().open(PHONE_REQUIRED_EMAIL_OPTIONAL).submit(EMAIL, PHONE)
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        journey.verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Email)))
        journey.emailCodeSent()

        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(EMAIL)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Phone))
    }

    @Test
    fun `the server asks for the other kind's entry - it says the code's kind is verified`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL)
            .submit(EMAIL, SignupIdentifier(SignupKind.Phone, "")).emailCodeSent()

        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))

        assertThat((journey.state as SignupState.Form).entryKind).isEqualTo(SignupKind.Phone)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    @Test
    fun `the server asks for nothing - the form comes back and nothing is said`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL)
            .submit(EMAIL, SignupIdentifier(SignupKind.Phone, "")).emailCodeSent()

        journey.verify(SignupNext.AskFor(emptyList()))

        assertThat((journey.state as SignupState.Form).entryKind).isNull()
        assertThat(journey.effects).isEmpty()
    }

    @Test
    fun `one identifier - even when the server asks for another kind, nothing is said`() {
        val journey = Journey().open(SignupRoles(listOf(SignupKind.Phone))).submit(PHONE)
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        journey.verify(SignupNext.AskFor(listOf(SignupKind.Email)))

        assertThat((journey.state as SignupState.Form).entryKind).isEqualTo(SignupKind.Email)
        assertThat(journey.effects).isEmpty()
    }

    @Test
    fun `the server asks again for the kind just verified - nothing was accepted, so nothing is said`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()

        journey.verify(SignupNext.AskFor(listOf(SignupKind.Email)))

        assertThat((journey.state as SignupState.Form).entryKind).isEqualTo(SignupKind.Email)
        assertThat(journey.effects).isEmpty()
    }

    @Test
    fun `try again after the connection dropped sending the held phone - says the email is verified`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        assertThat(journey.state).isInstanceOf(SignupState.Failed::class.java)
        assertThat(journey.effects).isEmpty()

        journey.intent(SignupIntent.Retry)
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(PHONE)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    @Test
    fun `the last code - creates the account, and says nothing more`() {
        val journey = journeyAtPhoneCode()
        val saidBefore = journey.effects.size

        journey.verify(SignupNext.ReadyToCreate())

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
        assertThat(journey.effects).hasSize(saidBefore)
    }

    @Test
    fun `an optional phone left empty, or a single identifier - the first code says nothing`() {
        val optionalEmpty = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL)
            .submit(EMAIL, SignupIdentifier(SignupKind.Phone, "")).emailCodeSent()
            .verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone)))
        val single = Journey().open(SignupRoles(listOf(SignupKind.Email)), SignupNext.AskFor(listOf(SignupKind.Email)))
            .submit(EMAIL).emailCodeSent().verify(SignupNext.ReadyToCreate())

        listOf(optionalEmpty, single).forEach { journey ->
            assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount)
            assertThat(journey.effects).isEmpty()
        }
    }

    @Test
    fun `the held phone is turned down - the form comes back to fix it, without a notice`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.InvalidPhone))

        assertThat(journey.state).isInstanceOf(SignupState.Form::class.java)
        assertThat(journey.effects).isEmpty()
    }

    @Test
    fun `returning to the phone's code by edit - does not say it again`() {
        val journey = journeyAtPhoneCode()
        journey.intent(SignupIntent.Back)

        journey.submit(EMAIL, PHONE)

        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(PHONE)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    // endregion

    // region telling the app an account was created

    @Test
    fun `a new account - by the last code, by skip, by going on without it - is told once each`() {
        val byLastCode = journeyAtPhoneCode().verify(SignupNext.ReadyToCreate())
        val bySkip = journeyAtPhoneCode(EMAIL_REQUIRED_PHONE_OPTIONAL).apply { intent(SignupIntent.Skip) }
        val byGoingOn = journeyAtPhoneCode(EMAIL_REQUIRED_PHONE_OPTIONAL).apply {
            intent(SignupIntent.SubmitCode(CODE))
            outcome(SignupOutcome.RequestFailed(SignupError.Network))
            intent(SignupIntent.Skip)
        }

        listOf(byLastCode, bySkip, byGoingOn).forEach { journey ->
            val credentials = mockk<Credentials>()
            journey.outcome(SignupOutcome.AccountCreated(credentials))

            assertThat(journey.state).isEqualTo(SignupState.Authenticated)
            assertThat(journey.effects.filter { it !is SignupEffect.Verified })
                .containsExactly(SignupEffect.AccountCreated(credentials))
        }
    }

    @Test
    fun `try again after the account request was lost - tells the app once`() {
        val journey = journeyAtPhoneCode().verify(SignupNext.ReadyToCreate())
        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))
        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Network, SignupRetry.CreateAccount))
        val credentials = mockk<Credentials>()

        journey.intent(SignupIntent.Retry)
        journey.outcome(SignupOutcome.AccountCreated(credentials))
        journey.outcome(SignupOutcome.AccountCreated(mockk<Credentials>()))

        assertThat(journey.effects.filterIsInstance<SignupEffect.AccountCreated>())
            .containsExactly(SignupEffect.AccountCreated(credentials))
    }

    @Test
    fun `an existing account, at the first code or at the second - signs in, and says no account was created`() {
        val atFirst = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        val atSecond = journeyAtPhoneCode()

        listOf(atFirst, atSecond).forEach { journey ->
            val credentials = mockk<Credentials>()
            journey.intent(SignupIntent.SubmitCode(CODE))
            journey.outcome(SignupOutcome.Verified(SignupProgress.SignedIn(credentials)))

            assertThat(journey.state).isEqualTo(SignupState.Authenticated)
            assertThat(journey.effects.filter { it !is SignupEffect.Verified })
                .containsExactly(SignupEffect.SignedIn(credentials))
        }
    }

    @Test
    fun `the sign-up is left while the account is made - the answer tells nobody anything`() {
        val journey = journeyAtPhoneCode().verify(SignupNext.ReadyToCreate())
        journey.intent(SignupIntent.Leave)

        journey.outcome(SignupOutcome.AccountCreated(mockk<Credentials>()))

        assertThat(journey.state).isEqualTo(SignupState.Idle)
        assertThat(journey.effects.filterIsInstance<SignupEffect.AccountCreated>()).isEmpty()
    }

    // endregion

    @Test
    fun `what was typed - is never written out`() {
        val journey = Journey().open(BOTH_REQUIRED)
        val shown = mutableListOf<Any>(journey.state)
        journey.submit(EMAIL, PHONE).emailCodeSent()
        shown += journey.state
        journey.intent(SignupIntent.Back)
        shown += journey.state
        shown += SignupIntent.SubmitForm(listOf(EMAIL, PHONE))

        shown.forEach {
            assertThat(it.toString()).doesNotContain(ADDRESS)
            assertThat(it.toString()).doesNotContain(NUMBER)
        }
    }

    // region helpers

    /** Runs the reducer the way [SignupViewModel] does: each update's state replaces the last, its commands are kept. */
    private inner class Journey(var state: SignupState = SignupState.Idle) {
        private val commands = mutableListOf<SignupCommand>()

        /** What the host was asked to do, in order. */
        val effects = mutableListOf<SignupEffect>()

        /** What went to the server, in order. */
        val requests: List<SignupCommand>
            get() = commands.filter { it != SignupCommand.CountDownResend && it != SignupCommand.CancelWork }

        fun open(roles: SignupRoles, next: SignupNext = SignupNext.AskFor(roles.all)) = apply {
            intent(SignupIntent.Start)
            outcome(SignupOutcome.Opened(roles, next))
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

        private fun record(update: SignupUpdate): SignupUpdate {
            state = update.state
            commands += update.commands
            update.effect?.let(effects::add)
            return update
        }
    }

    /** The email verified and the phone's code on show. */
    private fun journeyAtPhoneCode(roles: SignupRoles = BOTH_REQUIRED): Journey {
        val afterEmail = if (SignupKind.Phone in roles.required) {
            SignupNext.AskFor(listOf(SignupKind.Phone))
        } else {
            SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone))
        }
        return Journey().open(roles).submit(EMAIL, PHONE).emailCodeSent().verify(afterEmail).apply {
            outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
            outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))
        }
    }

    private companion object {
        const val ADDRESS = "jane@example.com"
        const val NUMBER = "+15551234567"
        const val CODE = "123456"
        val EMAIL = SignupIdentifier(SignupKind.Email, ADDRESS)
        val PHONE = SignupIdentifier(SignupKind.Phone, NUMBER)
        val BOTH_REQUIRED = SignupRoles(listOf(SignupKind.Email, SignupKind.Phone))
        val EMAIL_REQUIRED_PHONE_OPTIONAL = SignupRoles(listOf(SignupKind.Email), listOf(SignupKind.Phone))
        val PHONE_REQUIRED_EMAIL_OPTIONAL = SignupRoles(listOf(SignupKind.Phone), listOf(SignupKind.Email))
        val EMAIL_CHALLENGE = SignupChallenge(index = 0)
        val PHONE_TEXT_ONLY = SignupChallenge(1, "+1******4567", listOf(PhoneDeliveryMethod.TEXT))
        val PHONE_BOTH_WAYS =
            SignupChallenge(1, "+1******4567", listOf(PhoneDeliveryMethod.TEXT, PhoneDeliveryMethod.VOICE))
    }

    // endregion
}
