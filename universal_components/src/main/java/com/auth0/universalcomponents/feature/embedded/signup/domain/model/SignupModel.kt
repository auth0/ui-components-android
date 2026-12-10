package com.auth0.universalcomponents.feature.embedded.signup.domain.model

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.embedded.authorize.SignupPasswordComplexity.CharacterType
import com.auth0.android.result.Credentials

/**
 * What a new account can be identified by. A kind the server offers that isn't here is left out, so the flow never
 * shows a screen it can't finish. Adding one is a new case: the compiler then lists each exhaustive `when` that needs it,
 * but not the rules written as plain comparisons, such as [recoversExpiredCode].
 */
internal enum class SignupKind {
    Email,
    Phone;

    /**
     * Whether a code that timed out can be replaced from the code screen, which starts the sign-up over for the same
     * identifier. A kind without it ends the sign-up instead.
     */
    val recoversExpiredCode: Boolean get() = this == Phone
}

/**
 * What the user typed for one [kind]; a phone number is in E.164 form. It is personal data, so [toString] leaves
 * [value] out, as it does a code.
 */
internal data class SignupIdentifier(val kind: SignupKind, val value: String) {
    override fun toString(): String = "SignupIdentifier(kind=$kind)"
}

/**
 * Which kinds a sign-up asks for, and whether it requires a passkey, read once when it opens. However it is built, each
 * kind appears once, in kind order (email before phone), and a required kind is never also optional.
 */
@ConsistentCopyVisibility
internal data class SignupRoles private constructor(
    val required: List<SignupKind>,
    val optional: List<SignupKind>,
    val requiresPasskey: Boolean,
) {
    /** Every kind the sign-up asks for, in the order they are sent: required first. */
    val all: List<SignupKind> get() = required + optional

    companion object {
        operator fun invoke(
            required: List<SignupKind>,
            optional: List<SignupKind> = emptyList(),
            requiresPasskey: Boolean = false,
        ): SignupRoles =
            SignupRoles(
                required = SignupKind.entries.filter { it in required },
                optional = SignupKind.entries.filter { it in optional && it !in required },
                requiresPasskey = requiresPasskey,
            )
    }
}

/** A sign-up that just opened: what it asks for, and what to do first. */
internal data class SignupOpened(val roles: SignupRoles, val next: SignupNext)

/**
 * A code the server will send. [index] is the server's, passed back unchanged. [sentTo] is the number where the server
 * says the code goes, as it hid it; null for an email, and for a number it hid completely, so the screen shows what was
 * typed. [deliveries] are the ways it will send the code, text first; empty for an email, which is only ever emailed.
 * A phone number is personal data even masked, so [toString] leaves [sentTo] out, as it does a typed number.
 */
internal data class SignupChallenge(
    val index: Int,
    val sentTo: String? = null,
    val deliveries: List<PhoneDeliveryMethod> = emptyList(),
) {
    override fun toString(): String = "SignupChallenge(index=$index, deliveries=$deliveries)"

    /** The way the first code goes: a text when the number takes one, else a call; null for an email. */
    val firstDelivery: PhoneDeliveryMethod?
        get() = if (PhoneDeliveryMethod.TEXT in deliveries) PhoneDeliveryMethod.TEXT else deliveries.firstOrNull()
}

/**
 * The passkey the server offers to create with the account. [requestJson] is its challenge and options as the server
 * sent them, ready for the system sheet. It holds the challenge, so [toString] leaves it out.
 */
internal data class SignupPasskeyOffer(val requestJson: String) {
    override fun toString(): String = "SignupPasskeyOffer(requestJson=***)"
}

/** What the server asks for next in a sign-up. It is read the same way after opening one and after a code. */
internal sealed interface SignupNext {

    /**
     * Enter these kinds, the required ones first. A kind still being verified is one of them, because entering it again
     * corrects it.
     */
    data class AskFor(val kinds: List<SignupKind>) : SignupNext

    /**
     * Every required identifier is verified: the account can be created. [stillAskedFor] are the kinds the server would
     * still take an entry for, so an optional one the user already typed is sent before the account is created.
     * [password] is the password the server takes with the account; null when it takes none. [passkey] is the passkey it
     * offers to create instead; null when it offers none, or the app didn't turn passkeys on.
     */
    data class ReadyToCreate(
        val stillAskedFor: List<SignupKind> = emptyList(),
        val password: PasswordPolicy? = null,
        val passkey: SignupPasskeyOffer? = null,
    ) : SignupNext

    /** The server asks for nothing this flow can give. */
    data object NothingToDo : SignupNext
}

/** Where a sign-up stands after a code was accepted. */
internal sealed interface SignupProgress {

    /** An account already existed for the identifier, so the server signed that user in. */
    data class SignedIn(val credentials: Credentials) : SignupProgress

    /** The sign-up goes on; [next] says how. */
    data class Continue(val next: SignupNext) : SignupProgress
}

/**
 * The password the server takes with the account: whether one [isRequired], and the rules it sent. The rules are only a
 * guide: the server checks its whole policy, so a password that meets them can still be refused. [minLength] is 0 when
 * the server sent none; [characterTypes] must all appear, in the server's order, each once.
 */
internal data class PasswordPolicy(
    val isRequired: Boolean,
    val minLength: Int = 0,
    val characterTypes: List<CharacterType> = emptyList(),
)
