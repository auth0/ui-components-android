package com.auth0.universalcomponents.feature.embedded.signup.data.mapper

import com.auth0.android.embedded.authorize.CredentialRequirement
import com.auth0.android.embedded.authorize.EmbeddedCapability
import com.auth0.android.embedded.authorize.IdentifierType
import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.embedded.authorize.SignupPassword
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.PasswordPolicy
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupRoles

// How the server's menu (`nextActions`) is read for sign-up. This is the only file that looks inside a `NextAction`
// for it, so a new kind of identifier changes it and the screens, and nothing in between.

internal val SignupKind.identifierType: IdentifierType
    get() = when (this) {
        SignupKind.Email -> IdentifierType.EMAIL
        SignupKind.Phone -> IdentifierType.PHONE
    }

/** The steps the server must be able to offer for this kind, so `authorize` never advertises one with no screen. */
internal val SignupKind.capabilities: Set<EmbeddedCapability>
    get() = when (this) {
        SignupKind.Email -> setOf(
            EmbeddedCapability.IDENTIFY_EMAIL,
            EmbeddedCapability.CHALLENGE_EMAIL,
            EmbeddedCapability.VERIFY_OTP,
        )

        SignupKind.Phone -> setOf(
            EmbeddedCapability.IDENTIFY_PHONE,
            EmbeddedCapability.CHALLENGE_PHONE,
            EmbeddedCapability.VERIFY_OTP,
        )
    }

/** The kind of a server identifier; null for one this flow has no screens for. */
private fun IdentifierType.toSignupKind(): SignupKind? = when (this) {
    IdentifierType.EMAIL -> SignupKind.Email
    IdentifierType.PHONE -> SignupKind.Phone
    IdentifierType.USERNAME -> null
}

/** Whether this action asks for [kind] to be entered, or entered again to correct it. */
private fun NextAction.asksFor(kind: SignupKind): Boolean = when (kind) {
    SignupKind.Email -> this is NextAction.IdentifyEmail
    SignupKind.Phone -> this is NextAction.IdentifyPhone
}

/**
 * The kind a code goes to and the server's offer to send it, when this action is one. A phone that lists no way to send
 * it is no offer: there is nothing to send. (The login treats that as a text.)
 */
private fun NextAction.toSignupChallenge(): Pair<SignupKind, SignupChallenge>? = when (this) {
    is NextAction.ChallengeEmail -> SignupKind.Email to SignupChallenge(index)
    is NextAction.ChallengePhone -> {
        val ways = PhoneDeliveryMethod.entries.filter { it in deliveryMethods }
        // A number the server hid completely (`*********`) tells the user nothing, so the screen shows what was typed.
        val named = identifier.takeIf { shown -> shown.any(Char::isDigit) }
        if (ways.isEmpty()) null else SignupKind.Phone to SignupChallenge(index, sentTo = named, deliveries = ways)
    }
    else -> null
}

/** What one sign-up asks for, from `NextAction.Signup`. */
internal data class SignupOffer(
    val roles: SignupRoles,
    /** The server requires a kind this flow has no screens for, so the sign-up can't be finished here. */
    val requiresUnsupportedKind: Boolean,
    /** The server requires a passkey, which this flow can't create. An optional one is left out. */
    val requiresPasskey: Boolean = false,
) {
    /** Whether this flow can create the account: a kind is required, each has screens, and no passkey is needed. */
    val isSupported: Boolean get() = !requiresUnsupportedKind && !requiresPasskey && roles.required.isNotEmpty()
}

/** The sign-up the server's menu offers, or null when it offers none. A kind with no screens here is left out. */
internal fun List<NextAction>.toSignupOffer(): SignupOffer? {
    val signup = filterIsInstance<NextAction.Signup>().firstOrNull() ?: return null
    val required = signup.identifiers.filter { it.required }.map { it.type.toSignupKind() }
    // A kind listed twice counts once: SignupRoles keeps each kind once, in order.
    val optional = signup.identifiers.filterNot { it.required }.mapNotNull { it.type.toSignupKind() }
    return SignupOffer(
        SignupRoles(required = required.filterNotNull(), optional = optional),
        requiresUnsupportedKind = null in required,
        requiresPasskey = signup.passkeyRequirement == CredentialRequirement.REQUIRED,
    )
}

/** The server's menu, read for sign-up. */
internal data class SignupMenu(
    /** Kinds the server will take an entry for, the required ones first. Includes one still being verified. */
    val askedFor: List<SignupKind>,
    /** The code the server will send for each kind it offers one for. */
    val challenges: Map<SignupKind, SignupChallenge>,
    /** Every required identifier is verified: the account can be created. */
    val canConfirm: Boolean,
    /** The password the server takes with the account; null when it takes none. */
    val password: PasswordPolicy? = null,
) {
    fun challengeFor(kind: SignupKind): SignupChallenge? = challenges[kind]

    val next: SignupNext
        get() = when {
            canConfirm -> SignupNext.ReadyToCreate(stillAskedFor = askedFor, password = password)
            askedFor.isNotEmpty() -> SignupNext.AskFor(askedFor)
            else -> SignupNext.NothingToDo
        }
}

/**
 * [required] are the kinds this sign-up requires: the ones asked for first, since a connection that requires a phone and
 * allows an email must not start on the email.
 */
internal fun List<NextAction>.toSignupMenu(required: List<SignupKind> = emptyList()): SignupMenu {
    val actions = this
    val confirm = actions.filterIsInstance<NextAction.ConfirmSignup>().firstOrNull()
    return SignupMenu(
        askedFor = SignupKind.entries.filter { kind -> actions.any { it.asksFor(kind) } }.sortedBy { it !in required },
        challenges = buildMap {
            // The first offer for a kind is the one used.
            actions.forEach { action ->
                action.toSignupChallenge()?.let { (kind, challenge) -> if (kind !in this) put(kind, challenge) }
            }
        },
        canConfirm = confirm != null,
        password = confirm?.password?.toPasswordPolicy(),
    )
}

private fun SignupPassword.toPasswordPolicy() = PasswordPolicy(
    isRequired = required,
    minLength = complexity.minLength.coerceAtLeast(0),
    characterTypes = complexity.characterTypes.distinct(),
)
