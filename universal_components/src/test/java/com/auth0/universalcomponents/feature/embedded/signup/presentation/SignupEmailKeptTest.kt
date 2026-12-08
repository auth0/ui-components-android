package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.data.embeddedauth.passwordPolicy
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * What happens to the email the user typed when a step fails. A failure the user can fix, or retry, keeps it: on the
 * screen it came from, or on the entry it returns to. A failure that ends the sign-up does not: "Start over" is a new
 * sign-up with nothing typed.
 */
class SignupEmailKeptTest {

    private val reducer = SignupReducer()

    // region kept

    @Test
    fun `a wrong email the server names - stays in the field, under its message`() {
        val journey = Journey().open().submit()

        journey.outcome(SignupOutcome.RequestFailed(SignupError.InvalidEmail))

        val form = journey.state as SignupState.Form
        assertThat(form.error).isEqualTo(SignupFieldError(SignupKind.Email, SignupError.InvalidEmail))
        assertThat(form.isSubmitting).isFalse()
        assertThat(journey.state.email).isEqualTo(ADDRESS)
    }

    @Test
    fun `a lost connection sending the email - Try again returns to the entry with it, and sends nothing`() {
        val journey = Journey().open().submit()

        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        assertThat(journey.state).isInstanceOf(SignupState.Failed::class.java)
        assertThat(journey.state.email).isEqualTo(ADDRESS)
        journey.intent(SignupIntent.Retry)

        assertThat(journey.state).isInstanceOf(SignupState.Form::class.java)
        assertThat((journey.state as SignupState.Form).isSubmitting).isFalse()
        assertThat(journey.state.email).isEqualTo(ADDRESS)
        assertThat(journey.requests.count { it is SignupCommand.Identify }).isEqualTo(1)
    }

    @Test
    fun `the connection lost after the server accepted the email - Try again returns to the entry with it`() {
        val journey = Journey().open().submit()
        journey.outcome(SignupOutcome.Identified(EMAIL, CHALLENGE))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        journey.intent(SignupIntent.Retry)

        assertThat(journey.state).isInstanceOf(SignupState.Form::class.java)
        assertThat(journey.state.email).isEqualTo(ADDRESS)
    }

    @Test
    fun `a wrong code - stays on the code screen of that email`() {
        val journey = Journey().open().submit().codeSent()
        journey.intent(SignupIntent.SubmitCode(CODE))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.InvalidCode))

        val code = journey.state as SignupState.Code
        assertThat(code.error).isEqualTo(SignupError.InvalidCode)
        assertThat(code.identifier).isEqualTo(EMAIL)
        assertThat(journey.state.email).isEqualTo(ADDRESS)
    }

    @Test
    fun `a lost connection checking the code - Try again returns to the code screen`() {
        val journey = Journey().open().submit().codeSent()
        journey.intent(SignupIntent.SubmitCode(CODE))

        journey.outcome(SignupOutcome.RequestFailed(SignupError.Network))
        assertThat(journey.state.email).isEqualTo(ADDRESS)
        journey.intent(SignupIntent.Retry)

        assertThat((journey.state as SignupState.Code).identifier).isEqualTo(EMAIL)
    }

    @Test
    fun `back or Edit from the code screen - returns to the entry with the email`() {
        val journey = Journey().open().submit().codeSent()

        journey.intent(SignupIntent.Back)

        assertThat(journey.state).isInstanceOf(SignupState.Form::class.java)
        assertThat(journey.state.email).isEqualTo(ADDRESS)
    }

    @Test
    fun `a lost connection creating the account with a password - Try again sends it again for that email`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        journey.outcome(SignupOutcome.CreateFailed(SignupError.Network))
        assertThat(journey.state.email).isEqualTo(ADDRESS)
        journey.intent(SignupIntent.Retry)

        assertThat(journey.state).isInstanceOf(SignupState.Password::class.java)
        assertThat(journey.state.email).isEqualTo(ADDRESS)
    }

    @Test
    fun `a password the policy refuses - stays on the password screen of that email`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))

        journey.outcome(SignupOutcome.CreateFailed(SignupError.InvalidPassword))

        assertThat(journey.state.email).isEqualTo(ADDRESS)
    }

    // endregion

    // region not kept

    @Test
    fun `a failure that ends the sign-up - Start over is a new sign-up, so the email is not kept`() {
        listOf(SignupError.TooManyWrongCodes, SignupError.CodeExpired, SignupError.Ended).forEach { error ->
            val journey = Journey().open().submit().codeSent()
            journey.intent(SignupIntent.SubmitCode(CODE))
            journey.outcome(SignupOutcome.RequestFailed(error))
            assertThat((journey.state as SignupState.Failed).retry).isNull()

            journey.intent(SignupIntent.Retry)
            journey.outcome(SignupOutcome.Opened(EMAIL_ONLY, SignupNext.AskFor(listOf(SignupKind.Email))))

            assertThat(journey.state.email).isEmpty()
        }
    }

    @Test
    fun `a password found in a data breach - Start over is a new sign-up, so the email is not kept`() {
        val journey = journeyAtPassword()
        journey.intent(SignupIntent.SubmitPassword(GOOD))
        journey.outcome(SignupOutcome.CreateFailed(SignupError.PasswordLeaked))

        journey.intent(SignupIntent.Retry)
        journey.outcome(SignupOutcome.Opened(EMAIL_ONLY, SignupNext.AskFor(listOf(SignupKind.Email))))

        assertThat(journey.state.email).isEmpty()
    }

    // endregion

    /** The email the screen on show, or the one an error screen returns to, would draw; null where there is none. */
    private val SignupState.email: String?
        get() = when (this) {
            is SignupState.Form -> draft.valueOf(SignupKind.Email)
            is SignupState.Code -> draft.valueOf(SignupKind.Email)
            is SignupState.Password -> draft.valueOf(SignupKind.Email)
            is SignupState.Failed -> when (val retry = retry) {
                is SignupRetry.ReturnTo -> retry.state.email
                is SignupRetry.ResendPassword -> retry.screen.email
                else -> null
            }
            else -> null
        }

    private fun journeyAtPassword() = Journey().open().submit().codeSent()
        .apply {
            intent(SignupIntent.SubmitCode(CODE))
            outcome(
                SignupOutcome.Verified(
                    SignupProgress.Continue(SignupNext.ReadyToCreate(password = passwordPolicy())),
                ),
            )
        }

    private inner class Journey(var state: SignupState = SignupState.Idle) {
        private val commands = mutableListOf<SignupCommand>()

        val requests: List<SignupCommand>
            get() = commands.filter { it != SignupCommand.CountDownResend && it != SignupCommand.CancelWork }

        fun open() = apply {
            intent(SignupIntent.Start)
            outcome(SignupOutcome.Opened(EMAIL_ONLY, SignupNext.AskFor(listOf(SignupKind.Email))))
        }

        fun submit() = apply { intent(SignupIntent.SubmitForm(listOf(EMAIL))) }

        fun codeSent() = apply {
            outcome(SignupOutcome.Identified(EMAIL, CHALLENGE))
            outcome(SignupOutcome.CodeSent(EMAIL, CHALLENGE, delivery = null))
        }

        fun intent(intent: SignupIntent) = record(reducer.handleIntent(state, intent))

        fun outcome(outcome: SignupOutcome) = record(reducer.handleOutcome(state, outcome))

        private fun record(update: SignupUpdate) {
            state = update.state
            commands += update.commands
        }
    }

    private companion object {
        const val ADDRESS = "jane@example.com"
        const val CODE = "123456"
        const val GOOD = "sunrise42"
        val EMAIL = SignupIdentifier(SignupKind.Email, ADDRESS)
        val EMAIL_ONLY = SignupRoles(listOf(SignupKind.Email))
        val CHALLENGE = SignupChallenge(index = 0)
    }
}
