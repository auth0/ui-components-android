package com.auth0.universalcomponents.feature.embedded.signup.data.mapper

import com.auth0.android.embedded.authorize.CredentialRequirement
import com.auth0.android.embedded.authorize.EmbeddedCapability
import com.auth0.android.embedded.authorize.IdentifierType
import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.embedded.authorize.SignupIdentifier
import com.auth0.android.embedded.authorize.SignupPasswordComplexity.CharacterType
import com.auth0.universalcomponents.data.embeddedauth.ES256
import com.auth0.universalcomponents.data.embeddedauth.RS256
import com.auth0.universalcomponents.data.embeddedauth.confirmSignup
import com.auth0.universalcomponents.data.embeddedauth.confirmSignupOfferingPasskey
import com.auth0.universalcomponents.data.embeddedauth.passwordPolicy
import com.auth0.universalcomponents.data.embeddedauth.sdkInstance
import com.auth0.universalcomponents.data.embeddedauth.signupOffer
import com.auth0.universalcomponents.data.embeddedauth.signupPassword
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupPasskeyOffer
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SignupMenuTest {

    // region the offer

    @Test
    fun `offer - no sign-up in the menu - there is none`() {
        assertThat(listOf(NextAction.IdentifyEmail).toSignupOffer()).isNull()
        assertThat(emptyList<NextAction>().toSignupOffer()).isNull()
    }

    @Test
    fun `offer - the same kind required twice - counts once`() {
        val offer = listOf(signup(EMAIL to true, EMAIL to true)).toSignupOffer()

        assertThat(offer?.roles?.required).containsExactly(SignupKind.Email)
        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
    }

    @Test
    fun `offer - an email required - it can be finished here`() {
        val offer = listOf(signup(EMAIL to true)).toSignupOffer()

        assertThat(offer?.roles?.required).containsExactly(SignupKind.Email)
        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
    }

    @Test
    fun `offer - an optional kind besides the required email - is read, and one with no screens is left out`() {
        val offer = listOf(signup(EMAIL to true, PHONE to false, USERNAME to false)).toSignupOffer()

        assertThat(offer?.roles?.required).containsExactly(SignupKind.Email)
        assertThat(offer?.roles?.optional).containsExactly(SignupKind.Phone)
        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
    }

    @Test
    fun `offer - a phone required - it can be finished here`() {
        val offer = listOf(signup(PHONE to true)).toSignupOffer()

        assertThat(offer?.roles?.required).containsExactly(SignupKind.Phone)
        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
    }

    @Test
    fun `offer - a phone required and an email allowed - only the phone is required`() {
        val offer = listOf(signup(EMAIL to false, PHONE to true)).toSignupOffer()

        assertThat(offer?.roles?.required).containsExactly(SignupKind.Phone)
        assertThat(offer?.roles?.optional).containsExactly(SignupKind.Email)
        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
    }

    @Test
    fun `offer - a password required with an email - it can be finished here`() {
        val offer = listOf(signup(EMAIL to true, PHONE to false, password = REQUIRED)).toSignupOffer()

        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
    }

    @Test
    fun `offer - a password with a phone and no email - it can be finished here`() {
        listOf(
            signup(PHONE to true, password = REQUIRED),
            signup(PHONE to true, EMAIL to false, password = REQUIRED),
            signup(PHONE to true, password = CredentialRequirement.OPTIONAL),
        ).forEach { offered ->
            assertThat(listOf(offered).toSignupOffer()?.isSupported(offersPasskey = false)).isTrue()
        }
    }

    @Test
    fun `offer - a username required - it can't be finished here, since there is no screen for it`() {
        val offer = listOf(signup(USERNAME to true)).toSignupOffer()

        assertThat(offer?.requiresUnsupportedKind).isTrue()
        assertThat(offer?.isSupported(offersPasskey = false)).isFalse()
    }

    @Test
    fun `offer - a passkey required, the app not offering one - it can't be finished here`() {
        val offer = listOf(signup(EMAIL to true, passkey = CredentialRequirement.REQUIRED)).toSignupOffer()

        assertThat(offer?.roles?.requiresPasskey).isTrue()
        assertThat(offer?.isSupported(offersPasskey = false)).isFalse()
    }

    @Test
    fun `offer - a passkey required, the app offering one - it can be finished`() {
        val offer = listOf(signup(EMAIL to true, passkey = CredentialRequirement.REQUIRED)).toSignupOffer()

        assertThat(offer?.isSupported(offersPasskey = true)).isTrue()
    }

    @Test
    fun `offer - an optional passkey - is not required, and the account can be created without one`() {
        val offer = listOf(signup(EMAIL to true, passkey = CredentialRequirement.OPTIONAL)).toSignupOffer()

        assertThat(offer?.roles?.requiresPasskey).isFalse()
        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
        assertThat(offer?.isSupported(offersPasskey = true)).isTrue()
    }

    @Test
    fun `offer - an app offering a passkey - doesn't make an unsupported kind finishable`() {
        val offer = listOf(signup(USERNAME to true, passkey = CredentialRequirement.OPTIONAL)).toSignupOffer()

        assertThat(offer?.isSupported(offersPasskey = true)).isFalse()
    }

    @Test
    fun `offer - an email and a phone both required - it can be finished here`() {
        val offer = listOf(signup(EMAIL to true, PHONE to true)).toSignupOffer()

        assertThat(offer?.roles?.required).containsExactly(SignupKind.Email, SignupKind.Phone).inOrder()
        assertThat(offer?.isSupported(offersPasskey = false)).isTrue()
    }

    @Test
    fun `offer - nothing required - it can't be finished here`() {
        assertThat(listOf(signup(EMAIL to false)).toSignupOffer()?.isSupported(offersPasskey = false)).isFalse()
    }

    // endregion

    // region the menu

    @Test
    fun `menu - the email asked for - is what comes next`() {
        val menu = listOf<NextAction>(NextAction.IdentifyEmail).toSignupMenu()

        assertThat(menu.askedFor).containsExactly(SignupKind.Email)
        assertThat(menu.next).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Email)))
    }

    @Test
    fun `menu - a code the server will send - is found`() {
        val menu = listOf<NextAction>(challengeEmail(at = 3)).toSignupMenu()

        assertThat(menu.challengeFor(SignupKind.Email)).isEqualTo(SignupChallenge(index = 3))
    }

    @Test
    fun `menu - the first code on offer - is the one`() {
        val menu = listOf<NextAction>(challengeEmail(at = 1), challengeEmail(at = 2)).toSignupMenu()

        assertThat(menu.challengeFor(SignupKind.Email)).isEqualTo(SignupChallenge(index = 1))
    }

    @Test
    fun `menu - a code on offer for each kind - each is found by the kind it goes to`() {
        val menu = listOf(challengePhone(1, PhoneDeliveryMethod.TEXT), challengeEmail(at = 0)).toSignupMenu()

        assertThat(menu.challengeFor(SignupKind.Email)).isEqualTo(SignupChallenge(index = 0))
        assertThat(menu.challengeFor(SignupKind.Phone)?.index).isEqualTo(1)
    }

    @Test
    fun `menu - both required and both asked for - the form asks for both, the email first`() {
        val menu = listOf<NextAction>(NextAction.IdentifyPhone, NextAction.IdentifyEmail)
            .toSignupMenu(required = listOf(SignupKind.Email, SignupKind.Phone))

        assertThat(menu.next).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Email, SignupKind.Phone)))
    }

    @Test
    fun `menu - one required and one optional - asks for the required one first`() {
        val actions = listOf<NextAction>(NextAction.IdentifyEmail, NextAction.IdentifyPhone)

        assertThat(actions.toSignupMenu(required = listOf(SignupKind.Phone)).next)
            .isEqualTo(SignupNext.AskFor(listOf(SignupKind.Phone, SignupKind.Email)))
    }

    @Test
    fun `menu - the first of two required is verified - only the other is asked for`() {
        val menu = listOf<NextAction>(NextAction.IdentifyPhone)
            .toSignupMenu(required = listOf(SignupKind.Email, SignupKind.Phone))

        assertThat(menu.next).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Phone)))
    }

    @Test
    fun `menu - the phone asked for - is what comes next, with no code yet`() {
        val menu = listOf<NextAction>(NextAction.IdentifyPhone).toSignupMenu()

        assertThat(menu.askedFor).containsExactly(SignupKind.Phone)
        assertThat(menu.challengeFor(SignupKind.Phone)).isNull()
        assertThat(menu.next).isEqualTo(SignupNext.AskFor(listOf(SignupKind.Phone)))
    }

    @Test
    fun `menu - a phone code on offer - keeps the mask and the ways the number takes, text first`() {
        val ways = arrayOf(PhoneDeliveryMethod.VOICE, PhoneDeliveryMethod.TEXT)
        val menu = listOf(challengePhone(2, *ways), NextAction.IdentifyPhone).toSignupMenu()

        assertThat(menu.challengeFor(SignupKind.Phone)).isEqualTo(
            SignupChallenge(
                index = 2,
                sentTo = MASKED_NUMBER,
                deliveries = listOf(PhoneDeliveryMethod.TEXT, PhoneDeliveryMethod.VOICE),
            ),
        )
        assertThat(menu.challengeFor(SignupKind.Phone)?.firstDelivery).isEqualTo(PhoneDeliveryMethod.TEXT)
    }

    @Test
    fun `menu - a number that only takes calls - is called first`() {
        val menu = listOf<NextAction>(challengePhone(0, PhoneDeliveryMethod.VOICE)).toSignupMenu()

        assertThat(menu.challengeFor(SignupKind.Phone)?.firstDelivery).isEqualTo(PhoneDeliveryMethod.VOICE)
    }

    @Test
    fun `menu - a phone code listing no way to send it - is no offer`() {
        assertThat(listOf<NextAction>(challengePhone(0)).toSignupMenu().challengeFor(SignupKind.Phone)).isNull()
    }

    @Test
    fun `menu - a number the server hid completely - names none`() {
        val hidden = challengePhone(0, PhoneDeliveryMethod.TEXT, masked = "+*********")

        assertThat(listOf<NextAction>(hidden).toSignupMenu().challengeFor(SignupKind.Phone)?.sentTo).isNull()
    }

    @Test
    fun `menu - both kinds asked for - the required one comes first`() {
        val actions = listOf(NextAction.IdentifyEmail, NextAction.IdentifyPhone)

        assertThat(actions.toSignupMenu().askedFor).containsExactly(SignupKind.Email, SignupKind.Phone).inOrder()
        assertThat(actions.toSignupMenu(required = listOf(SignupKind.Phone)).askedFor)
            .containsExactly(SignupKind.Phone, SignupKind.Email).inOrder()
        assertThat(actions.toSignupMenu(required = listOf(SignupKind.Phone)).next)
            .isEqualTo(SignupNext.AskFor(listOf(SignupKind.Phone, SignupKind.Email)))
    }

    @Test
    fun `menu - the account can be created - that comes before asking for anything`() {
        val menu = listOf(NextAction.IdentifyEmail, confirmSignup()).toSignupMenu()

        assertThat(menu.canConfirm).isTrue()
        assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate(stillAskedFor = listOf(SignupKind.Email)))
    }

    @Test
    fun `menu - the account step also offers a passkey, the app not offering one - it is left alone`() {
        val menu = listOf(confirmSignupOfferingPasskey()).toSignupMenu(required = listOf(SignupKind.Email))

        assertThat(menu.canConfirm).isTrue()
        assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate())
    }

    @Test
    fun `menu - the account step offers a passkey, the app offering one - it comes with the account step`() {
        val menu = listOf(confirmSignupOfferingPasskey(requestJson = REQUEST))
            .toSignupMenu(required = listOf(SignupKind.Email), offersPasskey = true)

        assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate(passkey = SignupPasskeyOffer(REQUEST)))
    }

    @Test
    fun `menu - a passkey and a password offered together - both come with the account step`() {
        val password = signupPassword(required = false)
        val menu = listOf(confirmSignupOfferingPasskey(requestJson = REQUEST, password = password))
            .toSignupMenu(offersPasskey = true)

        assertThat(menu.next).isEqualTo(
            SignupNext.ReadyToCreate(
                password = passwordPolicy(required = false),
                passkey = SignupPasskeyOffer(REQUEST),
            ),
        )
    }

    @Test
    fun `menu - the account step offers no passkey, the app offering one - there is none`() {
        val menu = listOf(confirmSignup()).toSignupMenu(offersPasskey = true)

        assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate())
    }

    @Test
    fun `menu - a passkey offer with no ES256 key - is left out, as if the server made none`() {
        val rsaOnly = listOf(confirmSignupOfferingPasskey(algorithms = listOf(RS256)))
            .toSignupMenu(offersPasskey = true)
        val noKey = listOf(confirmSignupOfferingPasskey(algorithms = emptyList()))
            .toSignupMenu(offersPasskey = true)

        assertThat(rsaOnly.next).isEqualTo(SignupNext.ReadyToCreate())
        assertThat(noKey.next).isEqualTo(SignupNext.ReadyToCreate())
    }

    @Test
    fun `menu - a passkey offer listing ES256 among others - is kept`() {
        val menu = listOf(confirmSignupOfferingPasskey(requestJson = REQUEST, algorithms = listOf(RS256, ES256)))
            .toSignupMenu(offersPasskey = true)

        assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate(passkey = SignupPasskeyOffer(REQUEST)))
    }

    @Test
    fun `a passkey offer - never prints what the server sent`() {
        assertThat(SignupPasskeyOffer(REQUEST).toString()).doesNotContain(REQUEST)
        assertThat(SignupNext.ReadyToCreate(passkey = SignupPasskeyOffer(REQUEST)).toString()).doesNotContain(REQUEST)
    }

    @Test
    fun `menu - the account takes a password - its rules come with it, whichever identifier is required`() {
        val password = signupPassword(required = false)

        listOf(SignupKind.Email, SignupKind.Phone).forEach { kind ->
            val menu = listOf(confirmSignup(password)).toSignupMenu(required = listOf(kind))

            assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate(password = passwordPolicy(required = false)))
        }
    }

    @Test
    fun `menu - a kind of character the server lists twice - is asked for once, and no length below 0`() {
        val twice = listOf(CharacterType.NUMBER, CharacterType.LOWERCASE, CharacterType.NUMBER)
        val password = signupPassword(minLength = -1, types = twice)

        val menu = listOf(confirmSignup(password)).toSignupMenu(required = listOf(SignupKind.Email))

        val expected = passwordPolicy(minLength = 0, types = listOf(CharacterType.NUMBER, CharacterType.LOWERCASE))
        assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate(password = expected))
    }

    @Test
    fun `menu - the account takes no password - none is asked for`() {
        val menu = listOf(confirmSignup()).toSignupMenu(required = listOf(SignupKind.Email))

        assertThat(menu.next).isEqualTo(SignupNext.ReadyToCreate())
    }

    @Test
    fun `menu - nothing this flow can use - there is nothing to do`() {
        val menu = listOf(NextAction.IdentifyUsername).toSignupMenu()

        assertThat(menu.askedFor).isEmpty()
        assertThat(menu.challenges).isEmpty()
        assertThat(menu.next).isEqualTo(SignupNext.NothingToDo)
    }

    @Test
    fun `menu - empty - there is nothing to do`() {
        assertThat(emptyList<NextAction>().toSignupMenu().next).isEqualTo(SignupNext.NothingToDo)
    }

    // endregion

    @Test
    fun `an email - is identified as one, and advertises its three steps`() {
        assertThat(SignupKind.Email.identifierType).isEqualTo(IdentifierType.EMAIL)
        assertThat(SignupKind.Email.capabilities).containsExactly(
            EmbeddedCapability.IDENTIFY_EMAIL,
            EmbeddedCapability.CHALLENGE_EMAIL,
            EmbeddedCapability.VERIFY_OTP,
        )
    }

    @Test
    fun `a phone - is identified as one, and advertises its three steps`() {
        assertThat(SignupKind.Phone.identifierType).isEqualTo(IdentifierType.PHONE)
        assertThat(SignupKind.Phone.capabilities).containsExactly(
            EmbeddedCapability.IDENTIFY_PHONE,
            EmbeddedCapability.CHALLENGE_PHONE,
            EmbeddedCapability.VERIFY_OTP,
        )
    }

    @Test
    fun `only a phone's expired code can be replaced from the code screen`() {
        assertThat(SignupKind.Phone.recoversExpiredCode).isTrue()
        assertThat(SignupKind.Email.recoversExpiredCode).isFalse()
    }

    private fun signup(
        vararg identifiers: Pair<IdentifierType, Boolean>,
        password: CredentialRequirement = CredentialRequirement.NONE,
        passkey: CredentialRequirement = CredentialRequirement.NONE,
    ): NextAction.Signup = signupOffer(
        identifiers.map { (type, required) ->
            sdkInstance<SignupIdentifier>(IdentifierType::class.java to type, Boolean::class.java to required)
        },
        password,
        passkey,
    )

    private fun challengeEmail(at: Int): NextAction.ChallengeEmail =
        sdkInstance(Int::class.java to at, String::class.java to "j***@example.com")

    private fun challengePhone(
        at: Int,
        vararg ways: PhoneDeliveryMethod,
        masked: String = MASKED_NUMBER,
    ): NextAction.ChallengePhone =
        sdkInstance(Int::class.java to at, String::class.java to masked, List::class.java to ways.toList())

    private companion object {
        const val MASKED_NUMBER = "+1XXXXXX4567"
        val EMAIL = IdentifierType.EMAIL
        val PHONE = IdentifierType.PHONE
        val USERNAME = IdentifierType.USERNAME
        val REQUIRED = CredentialRequirement.REQUIRED
        const val REQUEST = """{"challenge":"abc"}"""
    }
}
