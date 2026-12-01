package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.universalcomponents.data.embeddedauth.sdkInstance
import com.auth0.universalcomponents.feature.embedded.signup.data.mapper.toSignupMenu
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * A sign-up with two identifiers, driven by the menus the server would send, read by the mapper and fed to the reducer,
 * so a wrong assumption between the two shows up here and not on a device.
 */
class SignupMenuFlowTest {

    private val reducer = SignupReducer()

    @Test
    fun `a required email and an optional phone - the phone's code is skipped - the account is created`() {
        val roles = SignupRoles(required = listOf(SignupKind.Email), optional = listOf(SignupKind.Phone))

        var update = open(roles, listOf(NextAction.IdentifyEmail, NextAction.IdentifyPhone))
        assertThat((update.state as SignupState.Form).entryKind).isNull()

        update = reducer.handleIntent(update.state, SignupIntent.SubmitForm(listOf(EMAIL, PHONE)))
        assertThat(update.commands).containsExactly(SignupCommand.Identify(EMAIL))

        val afterEmail = listOf(NextAction.ConfirmSignup, NextAction.IdentifyPhone)
        update = verifyEmailCode(update.state, roles, afterEmail)
        // The server still takes the phone the user typed, so it is sent by itself.
        assertThat(update.commands).containsExactly(SignupCommand.Identify(PHONE))

        update = sendPhoneCode(update.state)
        assertThat((update.state as SignupState.Code).draft.canSkip(SignupKind.Phone)).isTrue()

        update = reducer.handleIntent(update.state, SignupIntent.Skip)

        assertThat(update.state).isEqualTo(SignupState.Creating)
        assertThat(update.commands).containsExactly(SignupCommand.CreateAccount)
    }

    @Test
    fun `an email and a phone both required - each code in turn - the account is created after the second`() {
        val roles = SignupRoles(required = listOf(SignupKind.Email, SignupKind.Phone))

        var update = open(roles, listOf(NextAction.IdentifyEmail, NextAction.IdentifyPhone))
        update = reducer.handleIntent(update.state, SignupIntent.SubmitForm(listOf(EMAIL, PHONE)))

        update = verifyEmailCode(update.state, roles, afterEmail = listOf(NextAction.IdentifyPhone))
        assertThat(update.commands).containsExactly(SignupCommand.Identify(PHONE))

        update = sendPhoneCode(update.state)
        // Required, so it can't be skipped: the account waits for the code.
        assertThat((update.state as SignupState.Code).draft.canSkip(SignupKind.Phone)).isFalse()

        update = reducer.handleIntent(update.state, SignupIntent.SubmitCode(CODE))
        update = reducer.handleOutcome(update.state, verified(roles, listOf(NextAction.ConfirmSignup)))

        assertThat(update.commands).containsExactly(SignupCommand.CreateAccount)
    }

    private fun open(roles: SignupRoles, menu: List<NextAction>): SignupUpdate = reducer.handleOutcome(
        SignupState.Loading,
        SignupOutcome.Opened(roles, menu.toSignupMenu(roles.required).next),
    )

    /** The email is sent and its code goes out; the user's code is accepted, with [afterEmail] as the next menu. */
    private fun verifyEmailCode(form: SignupState, roles: SignupRoles, afterEmail: List<NextAction>): SignupUpdate {
        val challenge = challengeIn(challengeEmail(at = 0))
        var update = reducer.handleOutcome(form, SignupOutcome.Identified(EMAIL, challenge))
        update = reducer.handleOutcome(update.state, SignupOutcome.CodeSent(EMAIL, challenge, null))
        update = reducer.handleIntent(update.state, SignupIntent.SubmitCode(CODE))
        return reducer.handleOutcome(update.state, verified(roles, afterEmail))
    }

    /** The phone the reducer sent by itself is accepted, and its code goes out as the mapper read the offer. */
    private fun sendPhoneCode(code: SignupState): SignupUpdate {
        val challenge = challengeIn(challengePhone(at = 1))
        val identified = reducer.handleOutcome(code, SignupOutcome.Identified(PHONE, challenge))
        val sent = SignupOutcome.CodeSent(PHONE, challenge, challenge.firstDelivery)
        return reducer.handleOutcome(identified.state, sent)
    }

    private fun verified(roles: SignupRoles, menu: List<NextAction>) =
        SignupOutcome.Verified(SignupProgress.Continue(menu.toSignupMenu(roles.required).next))

    /** What `identify` returns for a menu holding [offer]: the code, as the mapper reads it. */
    private fun challengeIn(offer: NextAction) = listOf(offer).toSignupMenu().challenges.values.single()

    private fun challengeEmail(at: Int): NextAction.ChallengeEmail =
        sdkInstance(Int::class.java to at, String::class.java to "j***@example.com")

    private fun challengePhone(at: Int): NextAction.ChallengePhone = sdkInstance(
        Int::class.java to at,
        String::class.java to "+1XXXXXX4567",
        List::class.java to listOf(PhoneDeliveryMethod.TEXT),
    )

    private companion object {
        const val CODE = "123456"
        val EMAIL = SignupIdentifier(SignupKind.Email, "jane@example.com")
        val PHONE = SignupIdentifier(SignupKind.Phone, "+15551234567")
    }
}
