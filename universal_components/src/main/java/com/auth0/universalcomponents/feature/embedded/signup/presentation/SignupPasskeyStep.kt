package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupPasskeyOffer
import com.auth0.universalcomponents.utils.PasskeyCreation

// The passkey screen's rules, for SignupReducer: when it comes, what Create a passkey and "Continue without a passkey"
// do, how the system sheet's answer and the server's refusals are read, and Back from it. Pure, as the reducer is.
//
// The offer is the server's current one, held in the draft, and each offer is answered once: a refusal brings a new one,
// or none. Without one only going on without a passkey is left, and when the passkey is required the sign-up ends.

/**
 * The passkey screen, for an account that can be created with one: the draft holds an offer. [afterPassword] is the
 * password screen the user skipped to get here. A required passkey with nothing on offer can't be created, so the
 * sign-up isn't available. Null when no passkey is on offer and none is required.
 */
internal fun passkeyScreen(
    draft: SignupDraft,
    afterPassword: SignupLeftScreen.Password? = null,
): SignupState? = when {
    draft.passkeyOffer != null -> SignupState.Passkey(draft, afterPassword)
    draft.roles.requiresPasskey -> SignupState.Unavailable
    else -> null
}

/** Create a passkey: only while one is on offer and nothing is on its way. The host shows the sheet. */
internal fun startPasskey(state: SignupState): SignupUpdate {
    if (state !is SignupState.Passkey || state.isSubmitting) return SignupUpdate(state)
    val offer = state.offer ?: return SignupUpdate(state)
    return SignupUpdate(
        state.copy(sending = PasskeySending.Sheet),
        effect = SignupEffect.ShowPasskeySheet(offer.requestJson),
    )
}

/**
 * The account without a passkey, and without a password: only while a passkey is optional, and nothing is on its way.
 */
internal fun continueWithoutPasskey(state: SignupState): SignupUpdate {
    if (state !is SignupState.Passkey || state.isSubmitting || state.draft.roles.requiresPasskey) {
        return SignupUpdate(state)
    }
    return SignupUpdate(state.copy(sending = PasskeySending.ContinueWithout), listOf(SignupCommand.CreateAccount()))
}

/**
 * How the system sheet ended. Only counts while the screen waits for it. A passkey goes to the server. A closed sheet,
 * or one that couldn't run, can be tried again with the same offer. A device that can't create a passkey at all can't
 * be helped by trying again, so the offer is dropped.
 */
internal fun passkeyAnswered(state: SignupState, creation: PasskeyCreation): SignupUpdate {
    if (state !is SignupState.Passkey || state.sending != PasskeySending.Sheet) return SignupUpdate(state)
    return when (creation) {
        is PasskeyCreation.Created -> SignupUpdate(
            state.copy(sending = PasskeySending.Account),
            listOf(SignupCommand.CreateAccountWithPasskey(creation.registrationJson)),
        )

        is PasskeyCreation.NotCreated -> SignupUpdate(state.copy(sending = null, error = SignupError.PasskeyNotCreated))
        is PasskeyCreation.Unavailable -> offerDropped(state)
    }
}

/**
 * Back: to the password screen it came from, as it was left, else to the form, or with one identifier to its entry, with
 * the passkey screen kept for Continue to return to when nothing changed. Ignored while something is on its way (the
 * reducer checks that first).
 */
internal fun backFromPasskey(state: SignupState.Passkey): SignupUpdate {
    state.afterPassword?.let { return SignupUpdate(SignupState.Password(state.draft, it.rules, it.isRequired)) }
    val account = state.draft.account ?: return SignupUpdate(state, effect = SignupEffect.Exit)
    return backToFormKeeping(state.draft, SignupLeftScreen.Passkey(account))
}

/**
 * Creating the account from the passkey screen failed. A refusal with a new offer is answered by trying again; with
 * none, or when the connection was lost, the offer is gone (it can't be sent again, and the server's challenge is
 * spent). A registration the SDK couldn't send keeps the offer. A password the server wants after all asks for it. Any
 * other answer ends the sign-up.
 */
internal fun passkeyRefused(state: SignupState.Passkey, error: SignupError): SignupUpdate {
    if (state.sending == PasskeySending.ContinueWithout) return withoutPasskeyRefused(state, error)
    return when (error) {
        is SignupError.PasskeyRejected -> error.next?.let { newOffer(state, it) } ?: offerDropped(state)
        SignupError.PasskeyNotCreated -> SignupUpdate(state.copy(sending = null, error = SignupError.PasskeyNotCreated))
        SignupError.Network -> offerDropped(state)
        SignupError.PasswordRequired -> passwordWanted(state)
        else -> SignupUpdate(SignupState.Failed(error))
    }
}

/** The account request made with no credential failed. A lost connection sends the same request again. */
private fun withoutPasskeyRefused(state: SignupState.Passkey, error: SignupError): SignupUpdate {
    if (error == SignupError.PasswordRequired) return passwordWanted(state)
    return SignupUpdate(
        when (error) {
            is SignupError.Transient -> SignupState.Failed(error, SignupRetry.CreateAccount(state.draft))
            // No password was sent, so there is nothing to leave out: the sign-up can't be finished.
            SignupError.PasswordNotAccepted -> SignupState.Failed(SignupError.Ended)
            else -> SignupState.Failed(error)
        },
    )
}

/** The server refused the passkey and made a new offer, which the next try answers. */
private fun newOffer(state: SignupState.Passkey, offer: SignupPasskeyOffer): SignupUpdate = SignupUpdate(
    state.copy(draft = state.draft.withPasskey(offer), sending = null, error = SignupError.PasskeyNotCreated),
)

/**
 * Nothing is left to create a passkey with. Going on without one is all that remains, or the sign-up is over when the
 * connection requires a passkey.
 */
private fun offerDropped(state: SignupState.Passkey): SignupUpdate = SignupUpdate(
    if (state.draft.roles.requiresPasskey) {
        SignupState.Failed(SignupError.Ended)
    } else {
        state.copy(draft = state.draft.withPasskey(null), sending = null, error = SignupError.PasskeyUnavailable)
    },
)

/** The server wants a password after all: the password screen, required, with the rules of the one the user skipped. */
private fun passwordWanted(state: SignupState.Passkey): SignupUpdate = SignupUpdate(
    SignupState.Password(
        state.draft.copy(needsPassword = true),
        rules = state.afterPassword?.rules.orEmpty(),
        isRequired = true,
        error = SignupError.PasswordRequired,
    ),
)

/** [offer] as the server's current passkey offer; null drops it. */
private fun SignupDraft.withPasskey(offer: SignupPasskeyOffer?): SignupDraft =
    (next as? SignupNext.ReadyToCreate)?.let { copy(next = it.copy(passkey = offer)) } ?: this
