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
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupPasskeyOffer
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.auth0.universalcomponents.utils.PasskeyCreation
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

/**
 * A sign-up whose server offers a passkey for the account: the "Create a passkey" screen comes after the last code, or
 * after "Continue without password", and the account is created with the passkey the system sheet returns, or with
 * neither credential. Named after the cases of the product's sign-up scenarios.
 */
class SignupPasskeyTest {

    private val reducer = SignupReducer()

    // region getting there

    @Test
    fun `scenario 19 - no password, a passkey on offer - the passkey screen comes after the code, over a toast`() {
        val journey = journeyAtCode(EMAIL_ONLY)

        journey.verify(SignupNext.ReadyToCreate(passkey = OFFER))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.offer).isEqualTo(OFFER)
        assertThat(screen.afterPassword).isNull()
        assertThat(screen.draft.account).isEqualTo(EMAIL)
        assertThat(screen.isBusy).isFalse()
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Verify(CODE))
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Email))
    }

    @Test
    fun `scenario 19 - a phone sign-up - the passkey comes after the phone's code, for the phone`() {
        val journey = Journey().open(PHONE_ONLY).submit(PHONE)
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        journey.verify(SignupNext.ReadyToCreate(passkey = OFFER))

        assertThat((journey.state as SignupState.Passkey).draft.account).isEqualTo(PHONE)
        assertThat(journey.effects).containsExactly(SignupEffect.Verified(SignupKind.Phone))
    }

    @Test
    fun `scenario 19 - two identifiers - the passkey comes after both codes, and says the second was verified`() {
        val journey = Journey().open(BOTH_REQUIRED).submit(EMAIL, PHONE).emailCodeSent()
        journey.verify(SignupNext.AskFor(listOf(SignupKind.Phone)))
        journey.outcome(SignupOutcome.Identified(PHONE, PHONE_TEXT_ONLY))
        journey.outcome(SignupOutcome.CodeSent(PHONE, PHONE_TEXT_ONLY, PhoneDeliveryMethod.TEXT))

        journey.verify(SignupNext.ReadyToCreate(passkey = OFFER))

        assertThat(journey.state).isInstanceOf(SignupState.Passkey::class.java)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.Verified(SignupKind.Phone))
        assertThat(journey.requests.filterIsInstance<SignupCommand.CreateAccount>()).isEmpty()
    }

    @Test
    fun `scenario 20 - a password collected - only the password screen comes, and the offer waits in the draft`() {
        val journey = journeyAtCode(EMAIL_ONLY)

        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD, passkey = OFFER))

        val screen = journey.state as SignupState.Password
        assertThat(screen.draft.passkeyOffer).isEqualTo(OFFER)
    }

    @Test
    fun `scenario 20 - a required password - never leads to a passkey`() {
        val journey = journeyAtCode(EMAIL_ONLY)
        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD, passkey = OFFER))
        val screen = journey.state

        journey.intent(SignupIntent.ContinueWithoutPassword)

        assertThat(journey.state).isEqualTo(screen)
    }

    @Test
    fun `scenario 21 - Create account on the password screen - the account has the password only`() {
        val journey = journeyAtOptionalPassword()

        journey.intent(SignupIntent.SubmitPassword(GOOD))

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount(GOOD))
    }

    @Test
    fun `scenario 21 - Continue without password with a passkey on offer - the passkey screen, nothing sent`() {
        val journey = journeyAtOptionalPassword()
        val sent = journey.requests.size

        journey.intent(SignupIntent.ContinueWithoutPassword)

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.afterPassword).isEqualTo(SignupLeftScreen.Password(EMAIL, OPTIONAL_PASSWORD.rules, false))
        assertThat(screen.offer).isEqualTo(OFFER)
        assertThat(journey.requests).hasSize(sent)
    }

    @Test
    fun `scenario 21 - Continue without password and no offer - the account has no credential, as before`() {
        val journey = journeyAtCode(EMAIL_ONLY)
        journey.verify(SignupNext.ReadyToCreate(password = OPTIONAL_PASSWORD))

        journey.intent(SignupIntent.ContinueWithoutPassword)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
        assertThat((journey.state as SignupState.Password).sending).isEqualTo(PasswordSending.ContinueWithout)
    }

    @Test
    fun `not opted in - no offer was read, so the account is created as before`() {
        val journey = journeyAtCode(EMAIL_ONLY)

        journey.verify(SignupNext.ReadyToCreate())

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    // endregion

    // region Create a passkey

    @Test
    fun `Create a passkey - spins, and asks the host for the sheet with the offer, sending nothing`() {
        val journey = journeyAtPasskey()
        val sent = journey.requests.size

        journey.intent(SignupIntent.CreatePasskey)

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.sending).isEqualTo(PasskeySending.Sheet)
        assertThat(screen.isCreating).isTrue()
        assertThat(screen.isContinuingWithout).isFalse()
        assertThat(screen.isBusy).isTrue()
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.ShowPasskeySheet(OFFER.requestJson))
        assertThat(journey.requests).hasSize(sent)
    }

    @Test
    fun `the sheet is up - Create, Continue without and Back are ignored, so nothing is asked twice`() {
        val journey = journeyAtPasskey()
        journey.intent(SignupIntent.CreatePasskey)
        val sheet = journey.state
        val effects = journey.effects.size

        journey.intent(SignupIntent.CreatePasskey)
        journey.intent(SignupIntent.ContinueWithoutPasskey)
        journey.intent(SignupIntent.Back)

        assertThat(journey.state).isEqualTo(sheet)
        assertThat(journey.effects).hasSize(effects)
        assertThat(journey.requests.filterIsInstance<SignupCommand.CreateAccount>()).isEmpty()
    }

    @Test
    fun `the sheet returns a passkey - Create keeps spinning, and the account is created with it`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.CreatePasskey) }

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.sending).isEqualTo(PasskeySending.Account)
        assertThat(screen.isCreating).isTrue()
        assertThat(screen.isContinuingWithout).isFalse()
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccountWithPasskey(REGISTRATION))
    }

    @Test
    fun `the account created with a passkey - the credentials go to the host, as for a password`() {
        val credentials = mockk<Credentials>()
        val journey = journeyAtPasskey().apply {
            intent(SignupIntent.CreatePasskey)
            intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        }

        journey.outcome(SignupOutcome.AccountCreated(credentials))

        assertThat(journey.state).isEqualTo(SignupState.Authenticated)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.AccountCreated(credentials))
    }

    @Test
    fun `the sheet closed - says so above the button, keeps the offer, and Try again shows the sheet again`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.CreatePasskey) }

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.NotCreated(CLOSED)))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.sending).isNull()
        assertThat(screen.error).isEqualTo(SignupError.PasskeyNotCreated)
        assertThat(screen.offer).isEqualTo(OFFER)
        journey.intent(SignupIntent.CreatePasskey)
        assertThat((journey.state as SignupState.Passkey).error).isEqualTo(SignupError.PasskeyNotCreated)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.ShowPasskeySheet(OFFER.requestJson))
    }

    @Test
    fun `the sheet closed with its screen - the screen is as it was, with no message, and Create a passkey works again`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.CreatePasskey) }

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Cancelled))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.sending).isNull()
        assertThat(screen.error).isNull()
        assertThat(screen.offer).isEqualTo(OFFER)
        journey.intent(SignupIntent.CreatePasskey)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.ShowPasskeySheet(OFFER.requestJson))
    }

    @Test
    fun `a sheet cancelled by the system - keeps the message of the try before it`() {
        val journey = journeyAtPasskey().apply {
            intent(SignupIntent.CreatePasskey)
            intent(SignupIntent.PasskeyAnswered(PasskeyCreation.NotCreated(CLOSED)))
            intent(SignupIntent.CreatePasskey)
        }

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Cancelled))

        assertThat((journey.state as SignupState.Passkey).error).isEqualTo(SignupError.PasskeyNotCreated)
    }

    @Test
    fun `the sheet could not run - the same words, and the skip still works`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.CreatePasskey) }

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.NotCreated(IllegalStateException("no activity"))))
        journey.intent(SignupIntent.ContinueWithoutPasskey)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `a device that cannot create a passkey - the offer is dropped, and only the skip is left`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.CreatePasskey) }

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Unavailable(CLOSED)))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.error).isEqualTo(SignupError.PasskeyUnavailable)
        assertThat(screen.offer).isNull()
        journey.intent(SignupIntent.CreatePasskey)
        assertThat(journey.state).isEqualTo(screen)
        journey.intent(SignupIntent.ContinueWithoutPasskey)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `an answer from a sheet no screen is waiting for - is dropped`() {
        val journey = journeyAtPasskey()
        val screen = journey.state

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Unavailable(CLOSED)))

        assertThat(journey.state).isEqualTo(screen)
        assertThat(journey.requests.filterIsInstance<SignupCommand.CreateAccountWithPasskey>()).isEmpty()
    }

    // endregion

    // region the server refuses

    @Test
    fun `a passkey refused with a new offer - says so, and Try again answers the new offer`() {
        val journey = journeyAtPasskeySent()

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.sending).isNull()
        assertThat(screen.error).isEqualTo(SignupError.PasskeyNotCreated)
        assertThat(screen.offer).isEqualTo(NEW_OFFER)
        journey.intent(SignupIntent.CreatePasskey)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.ShowPasskeySheet(NEW_OFFER.requestJson))
    }

    @Test
    fun `a passkey refused with no new offer - the offer is dropped, and only the skip is left`() {
        val journey = journeyAtPasskeySent()

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(next = null)))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.error).isEqualTo(SignupError.PasskeyUnavailable)
        assertThat(screen.offer).isNull()
        journey.intent(SignupIntent.ContinueWithoutPasskey)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `a passkey the SDK could not send - nothing reached the server, so the offer is kept`() {
        val journey = journeyAtPasskeySent()

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyNotCreated))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.error).isEqualTo(SignupError.PasskeyNotCreated)
        assertThat(screen.offer).isEqualTo(OFFER)
        assertThat(screen.sending).isNull()
    }

    @Test
    fun `a lost connection while the passkey is sent - ends the sign-up, since the account may already exist`() {
        val journey = journeyAtPasskeySent()
        val sent = journey.requests.size

        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))

        // Neither the passkey nor an account without one can be sent: the SDK may have no session left.
        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
        assertThat(journey.requests).hasSize(sent)
    }

    @Test
    fun `a lost connection after the optional password - ends the sign-up as well`() {
        val journey = journeyAtOptionalPassword().apply {
            intent(SignupIntent.ContinueWithoutPassword)
            intent(SignupIntent.CreatePasskey)
            intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        }

        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
    }

    @Test
    fun `passkeys refused again and again - the third is the last, then only the skip is left`() {
        val journey = journeyAtPasskeySent()

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))
        assertThat((journey.state as SignupState.Passkey).draft.refusedPasskeys).isEqualTo(1)
        journey.intent(SignupIntent.CreatePasskey)
        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))
        assertThat((journey.state as SignupState.Passkey).offer).isEqualTo(NEW_OFFER)
        journey.intent(SignupIntent.CreatePasskey)
        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.offer).isNull()
        assertThat(screen.error).isEqualTo(SignupError.PasskeyUnavailable)
        journey.intent(SignupIntent.CreatePasskey)
        assertThat(journey.state).isEqualTo(screen)
        journey.intent(SignupIntent.ContinueWithoutPasskey)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `passkeys the SDK could not send, again and again - count the same, so the loop ends`() {
        val journey = journeyAtPasskeySent()

        repeat(2) {
            journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyNotCreated))
            assertThat((journey.state as SignupState.Passkey).offer).isEqualTo(OFFER)
            journey.intent(SignupIntent.CreatePasskey)
            journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        }
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyNotCreated))

        assertThat((journey.state as SignupState.Passkey).offer).isNull()
    }

    @Test
    fun `a sheet the user keeps closing - is never counted against them`() {
        val journey = journeyAtPasskey()

        repeat(5) {
            journey.intent(SignupIntent.CreatePasskey)
            journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.NotCreated(CLOSED)))
        }

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.offer).isEqualTo(OFFER)
        assertThat(screen.draft.refusedPasskeys).isEqualTo(0)
    }

    @Test
    fun `a required passkey refused again and again - ends the sign-up at the third`() {
        val journey = journeyAtPasskeySent(roles = PASSKEY_REQUIRED)

        repeat(2) {
            journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))
            journey.intent(SignupIntent.CreatePasskey)
            journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        }
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
    }

    @Test
    fun `the server wants a password after a passkey - the password screen, required, with its message`() {
        val journey = journeyAtPasskeySent()

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        val screen = journey.state as SignupState.Password
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.error).isEqualTo(SignupError.PasswordRequired)
        assertThat(screen.draft.needsPassword).isTrue()
        assertThat(screen.rules).isEmpty()
    }

    @Test
    fun `the server wants a password after a passkey that came after the optional password - its rules come back`() {
        val journey = journeyAtOptionalPassword().apply {
            intent(SignupIntent.ContinueWithoutPassword)
            intent(SignupIntent.CreatePasskey)
            intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        }

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        val screen = journey.state as SignupState.Password
        assertThat(screen.rules).isEqualTo(OPTIONAL_PASSWORD.rules)
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.error).isEqualTo(SignupError.PasswordRequired)
    }

    @Test
    fun `the tenant wants more after the passkey - ends the sign-up, as it does for a password`() {
        val journey = journeyAtPasskeySent()

        journey.outcome(SignupOutcome.CreateFailed(SignupError.MoreStepsRequired))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.MoreStepsRequired))
    }

    @Test
    fun `an answer that ends the sign-up - goes full screen with Start over`() {
        listOf(SignupError.Denied, SignupError.Ended, SignupError.TooManyAttempts).forEach { error ->
            val journey = journeyAtPasskeySent()

            journey.outcome(SignupOutcome.CreateFailed(error))

            assertThat(journey.state).isEqualTo(SignupState.Failed(error))
        }
    }

    // endregion

    // region Continue without a passkey

    @Test
    fun `Continue without a passkey - it spins alone, and the account has neither credential`() {
        val journey = journeyAtPasskey()

        journey.intent(SignupIntent.ContinueWithoutPasskey)

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.sending).isEqualTo(PasskeySending.ContinueWithout)
        assertThat(screen.isContinuingWithout).isTrue()
        assertThat(screen.isCreating).isFalse()
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `Continue without a passkey - the account created ends the sign-up with the credentials for the host`() {
        val credentials = mockk<Credentials>()
        val journey = journeyAtPasskey().apply { intent(SignupIntent.ContinueWithoutPasskey) }

        journey.outcome(SignupOutcome.AccountCreated(credentials))

        assertThat(journey.state).isEqualTo(SignupState.Authenticated)
        assertThat(journey.effects.last()).isEqualTo(SignupEffect.AccountCreated(credentials))
    }

    @Test
    fun `Continue without a passkey, a lost connection - full screen, and Try again creates the account`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.ContinueWithoutPasskey) }

        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))

        val failed = journey.state as SignupState.Failed
        assertThat(failed.error).isEqualTo(SignupError.Network)
        assertThat(failed.retry).isInstanceOf(SignupRetry.CreateAccount::class.java)
        journey.intent(SignupIntent.Retry)
        assertThat(journey.state).isInstanceOf(SignupState.Creating::class.java)
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount())
    }

    @Test
    fun `Continue without a passkey, then the password turns out required - asked for, with its message`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.ContinueWithoutPasskey) }

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        val screen = journey.state as SignupState.Password
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.error).isEqualTo(SignupError.PasswordRequired)
    }

    @Test
    fun `Continue without a passkey, a lost connection, then Try again finds the password required - no rules, no message`() {
        val journey = journeyAtPasskey().apply {
            intent(SignupIntent.ContinueWithoutPasskey)
            outcome(SignupOutcome.CreateFailed(SignupError.Network))
            intent(SignupIntent.Retry)
        }

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordRequired))

        val screen = journey.state as SignupState.Password
        assertThat(screen.isRequired).isTrue()
        assertThat(screen.rules).isEmpty()
        assertThat(screen.error).isNull()
    }

    @Test
    fun `Continue without a passkey - an answer that ends the sign-up goes full screen`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.ContinueWithoutPasskey) }

        journey.outcome(SignupOutcome.CreateFailed(SignupError.Denied))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Denied))
    }

    // endregion

    // region Back

    @Test
    fun `Back after the optional password - the password screen, as it was left`() {
        val journey = journeyAtOptionalPassword().apply { intent(SignupIntent.ContinueWithoutPassword) }

        journey.intent(SignupIntent.Back)

        val screen = journey.state as SignupState.Password
        assertThat(screen.rules).isEqualTo(OPTIONAL_PASSWORD.rules)
        assertThat(screen.isRequired).isFalse()
        assertThat(screen.isSubmitting).isFalse()
        assertThat(screen.error).isNull()
    }

    @Test
    fun `Back, Continue, Back after the optional password - each Back goes to the screen before it`() {
        val journey = journeyAtOptionalPassword().apply { intent(SignupIntent.ContinueWithoutPassword) }

        journey.intent(SignupIntent.Back)
        assertThat(journey.state).isInstanceOf(SignupState.Password::class.java)
        journey.intent(SignupIntent.Back)
        journey.submit(EMAIL)
        assertThat(journey.state).isInstanceOf(SignupState.Password::class.java)
        journey.intent(SignupIntent.ContinueWithoutPassword)
        assertThat((journey.state as SignupState.Passkey).afterPassword).isNotNull()
        journey.intent(SignupIntent.Back)

        assertThat(journey.state).isInstanceOf(SignupState.Password::class.java)
    }

    @Test
    fun `Back, Continue, Back with no password before it - the entry each time`() {
        val journey = journeyAtPasskey()

        journey.intent(SignupIntent.Back)
        journey.submit(EMAIL)
        assertThat(journey.state).isInstanceOf(SignupState.Passkey::class.java)
        journey.intent(SignupIntent.Back)

        assertThat((journey.state as SignupState.Form).entryKind).isEqualTo(SignupKind.Email)
    }

    @Test
    fun `a new offer after a refusal, then Back and Continue - the new offer comes back, not the old one`() {
        val journey = journeyAtPasskeySent()
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))

        journey.intent(SignupIntent.Back)
        journey.submit(EMAIL)

        assertThat((journey.state as SignupState.Passkey).offer).isEqualTo(NEW_OFFER)
    }

    @Test
    fun `refused passkeys, with Back and Continue between them - are counted together, so going back is no fresh three`() {
        val journey = journeyAtPasskeySent()

        repeat(2) {
            journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))
            journey.intent(SignupIntent.Back)
            journey.submit(EMAIL)
            assertThat((journey.state as SignupState.Passkey).offer).isEqualTo(NEW_OFFER)
            journey.intent(SignupIntent.CreatePasskey)
            journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
        }
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.offer).isNull()
        assertThat(screen.error).isEqualTo(SignupError.PasskeyUnavailable)
    }

    @Test
    fun `Back with no password before it - the entry, and the same value there returns to the passkey screen`() {
        val journey = journeyAtPasskey()
        val screen = journey.state
        val sent = journey.requests.size

        journey.intent(SignupIntent.Back)
        val entry = journey.state as SignupState.Form
        assertThat(entry.entryKind).isEqualTo(SignupKind.Email)
        journey.submit(SignupIdentifier(SignupKind.Email, " JANE@example.com "))

        assertThat(journey.state).isEqualTo(screen)
        assertThat(journey.requests).hasSize(sent)
        assertThat(journey.effects.last()).isNotEqualTo(SignupEffect.Exit)
    }

    @Test
    fun `Back with no password before it - another value goes to a new sign-up, as the verified code is spent`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.Back) }

        journey.submit(OTHER_EMAIL)

        assertThat(journey.requests.last()).isEqualTo(SignupCommand.Identify(OTHER_EMAIL, startsOver = true))
        val form = journey.state as SignupState.Form
        assertThat(form.draft.verified).isEmpty()
        assertThat(form.leftScreen).isNull()
    }

    @Test
    fun `Back with two identifiers - the form, whose Continue returns to the passkey screen`() {
        val journey = Journey().open(EMAIL_REQUIRED_PHONE_OPTIONAL).submit(EMAIL, NO_PHONE)
            .emailCodeSent()
            .verify(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Phone), passkey = OFFER))
        val screen = journey.state
        assertThat(screen).isInstanceOf(SignupState.Passkey::class.java)

        journey.intent(SignupIntent.Back)
        assertThat((journey.state as SignupState.Form).entryKind).isNull()
        journey.submit(EMAIL, NO_PHONE)

        assertThat(journey.state).isEqualTo(screen)
    }

    @Test
    fun `Back while something is on its way - waits`() {
        val sheet = journeyAtPasskey().apply { intent(SignupIntent.CreatePasskey) }
        val sent = journeyAtPasskeySent()
        val skipping = journeyAtPasskey().apply { intent(SignupIntent.ContinueWithoutPasskey) }

        listOf(sheet, sent, skipping).forEach { journey ->
            val shown = journey.state

            journey.intent(SignupIntent.Back)

            assertThat(journey.state).isEqualTo(shown)
        }
    }

    // endregion

    // region leaving, and what is secret

    @Test
    fun `the screen goes away while the sheet is up - the next visit starts over, and the late answer sends nothing`() {
        val journey = journeyAtPasskey().apply { intent(SignupIntent.CreatePasskey) }

        journey.intent(SignupIntent.Leave)
        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))

        assertThat(journey.state).isEqualTo(SignupState.Idle)
        assertThat(journey.requests.filterIsInstance<SignupCommand.CreateAccountWithPasskey>()).isEmpty()
    }

    @Test
    fun `the screen goes away while the passkey is sent - the next visit starts over, and the late answer is dropped`() {
        val journey = journeyAtPasskeySent()

        journey.intent(SignupIntent.Leave)
        journey.outcome(SignupOutcome.AccountCreated(mockk<Credentials>()))

        assertThat(journey.state).isEqualTo(SignupState.Idle)
        assertThat(journey.effects.filterIsInstance<SignupEffect.AccountCreated>()).isEmpty()
    }

    @Test
    fun `the challenge and the passkey - are never written out, nor anything that holds them`() {
        val secret = "super-secret-challenge"
        val offer = SignupPasskeyOffer(secret)
        val screen = journeyAtPasskey(offer).state as SignupState.Passkey
        val update = SignupUpdate(
            screen,
            commands = listOf(SignupCommand.CreateAccountWithPasskey(secret)),
            effect = SignupEffect.ShowPasskeySheet(secret),
        )

        listOf(
            SignupEffect.ShowPasskeySheet(secret),
            SignupCommand.CreateAccountWithPasskey(secret),
            SignupIntent.PasskeyAnswered(PasskeyCreation.Created(secret)),
            screen,
            screen.copy(sending = PasskeySending.Account),
            update,
        ).forEach { assertThat(it.toString()).doesNotContain(secret) }
    }

    // endregion

    // region a passkey that is required

    @Test
    fun `a required passkey - has no way around`() {
        val journey = journeyAtPasskey(roles = PASSKEY_REQUIRED)
        val screen = journey.state

        journey.intent(SignupIntent.ContinueWithoutPasskey)

        assertThat(journey.state).isEqualTo(screen)
        assertThat(journey.requests.filterIsInstance<SignupCommand.CreateAccount>()).isEmpty()
    }

    @Test
    fun `a required passkey, a lost connection - ends the sign-up, as nothing is left to try`() {
        val journey = journeyAtPasskeySent(roles = PASSKEY_REQUIRED)

        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
    }

    @Test
    fun `a required passkey refused with no new offer - ends the sign-up`() {
        val journey = journeyAtPasskeySent(roles = PASSKEY_REQUIRED)

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(next = null)))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
    }

    @Test
    fun `a required passkey refused with a new offer - Try again answers it`() {
        val journey = journeyAtPasskeySent(roles = PASSKEY_REQUIRED)

        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasskeyRejected(NEW_OFFER)))
        journey.intent(SignupIntent.CreatePasskey)

        assertThat(journey.effects.last()).isEqualTo(SignupEffect.ShowPasskeySheet(NEW_OFFER.requestJson))
    }

    @Test
    fun `a required passkey on a device that cannot create one - ends the sign-up`() {
        val journey = journeyAtPasskey(roles = PASSKEY_REQUIRED).apply { intent(SignupIntent.CreatePasskey) }

        journey.intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Unavailable(CLOSED)))

        assertThat(journey.state).isEqualTo(SignupState.Failed(SignupError.Ended))
    }

    @Test
    fun `a required passkey with no offer left - sign-up is not available`() {
        val journey = journeyAtCode(PASSKEY_REQUIRED)

        journey.verify(SignupNext.ReadyToCreate())

        assertThat(journey.state).isEqualTo(SignupState.Unavailable)
    }

    @Test
    fun `an optional password and a required passkey - the skip leads to a passkey that cannot be skipped`() {
        val journey = journeyAtCode(PASSKEY_REQUIRED)
        journey.verify(SignupNext.ReadyToCreate(password = OPTIONAL_PASSWORD, passkey = OFFER))

        journey.intent(SignupIntent.ContinueWithoutPassword)

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.draft.roles.requiresPasskey).isTrue()
        journey.intent(SignupIntent.ContinueWithoutPasskey)
        assertThat(journey.state).isEqualTo(screen)
    }

    @Test
    fun `an optional password, a required passkey and no offer - the skip finds sign-up not available`() {
        val journey = journeyAtCode(PASSKEY_REQUIRED)
        journey.verify(SignupNext.ReadyToCreate(password = OPTIONAL_PASSWORD))

        journey.intent(SignupIntent.ContinueWithoutPassword)

        assertThat(journey.state).isEqualTo(SignupState.Unavailable)
    }

    @Test
    fun `an optional password and a required passkey - Create account sends the password only`() {
        val journey = journeyAtCode(PASSKEY_REQUIRED)
        journey.verify(SignupNext.ReadyToCreate(password = OPTIONAL_PASSWORD, passkey = OFFER))

        journey.intent(SignupIntent.SubmitPassword(GOOD))

        // What the server makes of a password on a connection that wants a passkey is its call: today it only ever
        // sends an optional passkey.
        assertThat(journey.requests.last()).isEqualTo(SignupCommand.CreateAccount(GOOD))
    }

    @Test
    fun `a required password and a required passkey - only the password screen comes, with no skip`() {
        val journey = journeyAtCode(PASSKEY_REQUIRED)
        journey.verify(SignupNext.ReadyToCreate(password = REQUIRED_PASSWORD, passkey = OFFER))
        val screen = journey.state as SignupState.Password
        assertThat(screen.isRequired).isTrue()

        journey.intent(SignupIntent.ContinueWithoutPassword)

        assertThat(journey.state).isEqualTo(screen)
    }

    // endregion

    // region what the screen is given

    @Test
    fun `an optional passkey - can be created, and skipped`() {
        val screen = journeyAtPasskey().state as SignupState.Passkey

        assertThat(screen.canCreate).isTrue()
        assertThat(screen.canSkip).isTrue()
    }

    @Test
    fun `a required passkey - can be created, and not skipped`() {
        val screen = journeyAtPasskey(roles = PASSKEY_REQUIRED).state as SignupState.Passkey

        assertThat(screen.canCreate).isTrue()
        assertThat(screen.canSkip).isFalse()
    }

    @Test
    fun `an offer that is gone - leaves only the skip`() {
        val journey = journeyAtPasskey().apply {
            intent(SignupIntent.CreatePasskey)
            intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Unavailable(CLOSED)))
        }

        val screen = journey.state as SignupState.Passkey
        assertThat(screen.canCreate).isFalse()
        assertThat(screen.canSkip).isTrue()
    }

    // endregion

    private fun journeyAtCode(roles: SignupRoles) = Journey().open(roles).submit(EMAIL).emailCodeSent()

    private fun journeyAtPasskey(
        offer: SignupPasskeyOffer = OFFER,
        roles: SignupRoles = EMAIL_ONLY,
    ) = journeyAtCode(roles).verify(SignupNext.ReadyToCreate(passkey = offer))

    /** The passkey created, and the account on its way with it. */
    private fun journeyAtPasskeySent(roles: SignupRoles = EMAIL_ONLY) = journeyAtPasskey(roles = roles).apply {
        intent(SignupIntent.CreatePasskey)
        intent(SignupIntent.PasskeyAnswered(PasskeyCreation.Created(REGISTRATION)))
    }

    /** The password screen, optional, with a passkey also on offer. */
    private fun journeyAtOptionalPassword() = journeyAtCode(EMAIL_ONLY)
        .verify(SignupNext.ReadyToCreate(password = OPTIONAL_PASSWORD, passkey = OFFER))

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
        const val REGISTRATION = """{"id":"credential"}"""
        val OFFER = SignupPasskeyOffer("""{"challenge":"first"}""")
        val NEW_OFFER = SignupPasskeyOffer("""{"challenge":"second"}""")
        val CLOSED = IllegalStateException("closed")
        val EMAIL = SignupIdentifier(SignupKind.Email, "jane@example.com")
        val OTHER_EMAIL = SignupIdentifier(SignupKind.Email, "john@example.com")
        val PHONE = SignupIdentifier(SignupKind.Phone, "+15551234567")
        val NO_PHONE = SignupIdentifier(SignupKind.Phone, "")
        val EMAIL_ONLY = SignupRoles(listOf(SignupKind.Email))
        val PHONE_ONLY = SignupRoles(listOf(SignupKind.Phone))
        val BOTH_REQUIRED = SignupRoles(listOf(SignupKind.Email, SignupKind.Phone))
        val EMAIL_REQUIRED_PHONE_OPTIONAL = SignupRoles(listOf(SignupKind.Email), listOf(SignupKind.Phone))
        val PASSKEY_REQUIRED = SignupRoles(listOf(SignupKind.Email), requiresPasskey = true)
        val EMAIL_CHALLENGE = SignupChallenge(index = 0)
        val PHONE_TEXT_ONLY = SignupChallenge(1, "+1******4567", listOf(PhoneDeliveryMethod.TEXT))
        val REQUIRED_PASSWORD: PasswordPolicy = passwordPolicy(required = true)
        val OPTIONAL_PASSWORD: PasswordPolicy = passwordPolicy(required = false)
    }
}
