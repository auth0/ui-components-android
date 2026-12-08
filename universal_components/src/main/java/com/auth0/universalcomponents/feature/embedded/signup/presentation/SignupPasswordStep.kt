package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.universalcomponents.feature.embedded.signup.domain.model.PasswordPolicy
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError

// The password screen's rules, for SignupReducer: when it comes, what Create account and "Continue without password"
// do, Back from it, and what a refused account does to it. Pure, as the reducer is.

/**
 * The password screen once every identifier is verified, under the rules the server sent ([password]). With none sent,
 * only when the server said before that the account needs a password. Null when the account takes none.
 */
internal fun passwordScreen(draft: SignupDraft, password: PasswordPolicy?): SignupState.Password? = when {
    password != null ->
        SignupState.Password(draft, password.rules, isRequired = password.isRequired || draft.needsPassword)
    draft.needsPassword -> SignupState.Password(draft, rules = emptyList(), isRequired = true)
    else -> null
}

/** Create account: only with a password that meets every rule, and not while the account is on its way. */
internal fun submitPassword(state: SignupState, password: String): SignupUpdate {
    if (state !is SignupState.Password || state.isSubmitting || !state.rules.areMetBy(password)) {
        return SignupUpdate(state)
    }
    return askForAccount(state, PasswordRequest(PasswordSending.CreateAccount, password))
}

/** The account without a password: only while one is optional, and not while the account is on its way. */
internal fun continueWithoutPassword(state: SignupState): SignupUpdate {
    if (state !is SignupState.Password || state.isSubmitting || state.isRequired) return SignupUpdate(state)
    return askForAccount(state, PasswordRequest(PasswordSending.ContinueWithout))
}

/** "Try again" after a lost connection: the same request again, with the same password or none. */
internal fun resendPassword(retry: SignupRetry.ResendPassword): SignupUpdate =
    askForAccount(retry.screen, retry.request.copy(isRetry = true))

/**
 * Back: to the form, or with one identifier to its entry, with the password screen kept for Continue to return to when
 * nothing changed. The typed password is dropped.
 */
internal fun backFromPassword(state: SignupState.Password): SignupUpdate {
    val account = state.draft.account ?: return SignupUpdate(state, effect = SignupEffect.Exit)
    val left = SignupLeftScreen.Password(account, state.rules, state.isRequired)
    return SignupUpdate(
        SignupState.Form(state.draft, entryKind = account.kind.takeUnless { state.draft.isSeveral }, leftScreen = left),
    )
}

/**
 * Creating the account from the password screen failed. A password the server refused stays on the screen with the
 * message under the field; one it wants after all makes the password required. A password the connection doesn't take
 * is left out once, and the same request goes again. A lost connection goes full screen, and "Try again" sends the same
 * request again. Anything else ends the sign-up.
 */
internal fun passwordRefused(state: SignupState.Password, error: SignupError): SignupUpdate {
    val request = state.request ?: return SignupUpdate(state)
    val settled = state.copy(request = null)
    return when (error) {
        SignupError.PasswordNotAccepted -> if (request.password != null) {
            askForAccount(state, PasswordRequest(PasswordSending.CreateAccountWithout, isRetry = request.isRetry))
        } else {
            SignupUpdate(SignupState.Failed(SignupError.Ended))
        }

        SignupError.PasswordRequired -> SignupUpdate(
            settled.copy(
                draft = state.draft.copy(needsPassword = true),
                isRequired = true,
                error = SignupError.PasswordRequired,
            ),
        )

        is SignupError.Fixable -> SignupUpdate(settled.copy(error = error))
        is SignupError.Transient ->
            SignupUpdate(SignupState.Failed(error, SignupRetry.ResendPassword(settled, request)))
        else -> SignupUpdate(SignupState.Failed(error))
    }
}

private fun askForAccount(state: SignupState.Password, request: PasswordRequest) = SignupUpdate(
    state.copy(request = request, error = null),
    listOf(SignupCommand.CreateAccount(request.password)),
)
