package com.auth0.universalcomponents.feature.embedded.signup.presentation

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupNext
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress

/**
 * Every sign-up rule in one place: the state on show plus an input gives the next state, maybe with work to run and an
 * effect for the host. Pure, so it needs no Android, coroutines or SDK to test.
 *
 * An answer that arrives when no screen is waiting for it (the sign-up was left, or started over) is dropped: it can't
 * fail or advance a step the user is no longer on.
 */
internal class SignupReducer {

    val initialState: SignupState = SignupState.Idle

    fun handleIntent(state: SignupState, intent: SignupIntent): SignupUpdate = when (intent) {
        SignupIntent.Start -> if (state == SignupState.Idle) open() else SignupUpdate(state)
        is SignupIntent.SubmitForm -> submitForm(state, intent.identifiers)
        is SignupIntent.SubmitCode -> submitCode(state, intent.code)
        is SignupIntent.ChooseDelivery -> chooseDelivery(state, intent.delivery)
        SignupIntent.Resend -> resend(state)
        is SignupIntent.SubmitPassword -> submitPassword(state, intent.password)
        SignupIntent.ContinueWithoutPassword -> continueWithoutPassword(state)
        SignupIntent.CreatePasskey -> startPasskey(state)
        SignupIntent.ContinueWithoutPasskey -> continueWithoutPasskey(state)
        is SignupIntent.PasskeyAnswered -> passkeyAnswered(state, intent.creation)
        SignupIntent.Retry -> retry(state)
        SignupIntent.Back -> goBack(state)
        SignupIntent.Leave -> SignupUpdate(
            state.resumeAfterLeaving?.let { SignupState.Failed(SignupError.Unknown(LEFT_MIDWAY), it) } ?: SignupState.Idle,
            listOf(SignupCommand.CancelWork),
        )
    }

    fun handleOutcome(state: SignupState, outcome: SignupOutcome): SignupUpdate = when (outcome) {
        is SignupOutcome.Opened ->
            if (state == SignupState.Loading) proceed(SignupDraft(outcome.roles, outcome.next)) else SignupUpdate(state)
        is SignupOutcome.OpenFailed ->
            if (state == SignupState.Loading) openFailed(outcome.error) else SignupUpdate(state)
        is SignupOutcome.Identified -> identified(state, outcome)
        is SignupOutcome.CodeSent -> codeSent(state, outcome)
        is SignupOutcome.Verified -> verified(state, outcome.progress)
        is SignupOutcome.AccountCreated -> accountCreated(state, outcome)
        is SignupOutcome.RequestFailed -> requestFailed(state, outcome.error)
        is SignupOutcome.CreateFailed -> createFailed(state, outcome.error)
    }

    /**
     * [seconds] passed on the resend wait. It runs on the code screen, and on the error screen shown over it, so the
     * time spent there counts and "Try again" doesn't bring back a wait that stood still. Anywhere else the count is
     * over, and nothing goes on.
     */
    fun handleSecondsPassed(state: SignupState, seconds: Int): SignupUpdate {
        val waiting = state.waitingCode ?: return SignupUpdate(state)
        val counted = waiting.copy(resendSecondsLeft = (waiting.resendSecondsLeft - seconds).coerceAtLeast(0))
        return SignupUpdate(
            if (state is SignupState.Failed) state.copy(retry = SignupRetry.ReturnTo(counted)) else counted,
            commands = if (counted.resendSecondsLeft > 0) listOf(SignupCommand.CountDownResend) else emptyList(),
        )
    }

    // region intents

    private fun open() = SignupUpdate(SignupState.Loading, listOf(SignupCommand.Open))

    /**
     * Only the first kind still to verify is sent; the rest wait in the draft. When the first value is the one the
     * screen Edit came from still waits on, that screen comes back with nothing sent; so does the password screen Back
     * came from, when nothing is left to send or the verified value is unchanged.
     */
    private fun submitForm(state: SignupState, identifiers: List<SignupIdentifier>): SignupUpdate {
        if (state !is SignupState.Form || state.isSubmitting) return SignupUpdate(state)
        val draft = state.draft
        val typed = draft.typedFrom(identifiers, state.entryKind)
        if (!draft.roles.isCompleteIn(typed)) return SignupUpdate(state)
        // A kind asked for on its own is one the server wants again, so it isn't verified any more.
        val submitted = draft.copy(typed = typed, verified = draft.verified - setOfNotNull(state.entryKind))
        val left = state.leftScreen
        val first = submitted.pending.firstOrNull()
        if (left != null && left.followsEveryCode && left.isUnchangedBy(first)) return returnTo(left, draft)
        first ?: return if (submitted.next is SignupNext.ReadyToCreate) proceed(submitted) else SignupUpdate(state)
        if (left != null && left.identifier.isSameAs(first)) return returnTo(left, submitted)
        // Another value for an identifier already verified: its code is spent, so the value goes to a new sign-up.
        val startsOver = left?.followsEveryCode == true && first.kind in draft.verified
        val sending = if (startsOver) {
            state.copy(draft = submitted.copy(needsPassword = false), leftScreen = null)
        } else {
            state.copy(draft = submitted)
        }
        return SignupUpdate(
            sending.copy(isSubmitting = true, error = null),
            listOf(SignupCommand.Identify(first, startsOver)),
        )
    }

    private fun submitCode(state: SignupState, code: String): SignupUpdate {
        if (state !is SignupState.Code || !state.acceptsCode || code.isBlank()) return SignupUpdate(state)
        return SignupUpdate(
            state.copy(phase = CodePhase.Verifying, error = null),
            listOf(SignupCommand.Verify(code)),
        )
    }

    /** Only a way the number takes, and not while the code is on its way. */
    private fun chooseDelivery(state: SignupState, delivery: PhoneDeliveryMethod): SignupUpdate {
        if (state !is SignupState.Delivery || state.isSubmitting || delivery !in state.challenge.deliveries) {
            return SignupUpdate(state)
        }
        return SignupUpdate(
            state.copy(isSubmitting = true, error = null),
            listOf(SignupCommand.SendCode(state.identifier, state.challenge, delivery)),
        )
    }

    /**
     * Only once the wait is over, and not while something else is on its way. The code goes the way the last one went.
     * A code that timed out ended the server's sign-up with it, so a new one starts it over for the same identifier.
     */
    private fun resend(state: SignupState): SignupUpdate {
        if (state !is SignupState.Code || state.phase != CodePhase.Ready || state.resendSecondsLeft > 0) {
            return SignupUpdate(state)
        }
        val command = if (state.isExpired) {
            SignupCommand.ReplaceExpiredCode(state.identifier, state.delivery)
        } else {
            SignupCommand.SendCode(state.identifier, state.challenge, state.delivery)
        }
        return SignupUpdate(state.copy(phase = CodePhase.Resending, error = null), listOf(command))
    }

    /** Only from the error screen, and it does what that screen's retry says: nothing to return to opens again. */
    private fun retry(state: SignupState): SignupUpdate {
        if (state !is SignupState.Failed) return SignupUpdate(state)
        return when (val retry = state.retry) {
            is SignupRetry.ReturnTo -> SignupUpdate(retry.state, commands = countdownIfWaiting(retry.state))
            is SignupRetry.CreateAccount -> createAccount(retry.draft)
            is SignupRetry.ContinueAfterVerified -> planNext(retry.from)
            is SignupRetry.ResendPassword -> resendPassword(retry)
            SignupRetry.Reopen, null -> open()
        }
    }

    /**
     * Ignored while something is on its way. The code screen, the one that asks how to get the code, the password
     * screen and the passkey screen go back with what was typed and nothing sent: to the form with several identifiers,
     * else to that identifier's own entry (the passkey screen to the password screen it came from, if any). Anywhere
     * else leaves, because there is nothing to go back to.
     */
    private fun goBack(state: SignupState): SignupUpdate = when {
        state.isBusy -> SignupUpdate(state)
        state is SignupState.Code -> backToForm(
            state.draft,
            SignupLeftScreen.Code(state.identifier, state.challenge, state.delivery, state.isExpired),
        )
        state is SignupState.Delivery ->
            backToForm(state.draft, SignupLeftScreen.Delivery(state.identifier, state.challenge))
        state is SignupState.Password -> backFromPassword(state)
        state is SignupState.Passkey -> backFromPasskey(state)
        else -> SignupUpdate(state, effect = SignupEffect.Exit)
    }

    private fun backToForm(draft: SignupDraft, left: SignupLeftScreen) = SignupUpdate(
        if (draft.isSeveral) {
            SignupState.Form(draft, leftScreen = left)
        } else {
            SignupState.Form(draft, entryKind = left.identifier.kind)
        },
    )

    // endregion

    // region outcomes

    /**
     * One rule for every menu: once every required identifier is verified, create the account, after asking for a
     * password when the server takes one, else for a passkey when it offers one; else ask for the next identifier.
     */
    private fun proceed(
        draft: SignupDraft,
        from: SignupState = SignupState.Creating(draft),
    ): SignupUpdate = when (val next = draft.next) {
        // With several identifiers the form asks for all of them; else the entry of the one the server asks for.
        is SignupNext.AskFor ->
            SignupUpdate(SignupState.Form(draft, entryKind = next.kinds.firstOrNull().takeUnless { draft.isSeveral }))
        is SignupNext.ReadyToCreate -> (passwordScreen(draft, next.password) ?: passkeyScreen(draft))?.let { SignupUpdate(it) }
            ?: SignupUpdate(from, listOf(SignupCommand.CreateAccount()))
        // The server asks for nothing this flow can give, and there is nothing to try again.
        SignupNext.NothingToDo -> SignupUpdate(SignupState.Failed(SignupError.Unknown(NOTHING_TO_DO)))
    }

    private fun openFailed(error: SignupError): SignupUpdate = SignupUpdate(
        when (error) {
            SignupError.Unavailable -> SignupState.Unavailable
            is SignupError.Transient -> SignupState.Failed(error, SignupRetry.Reopen)
            else -> SignupState.Failed(error)
        },
    )

    /**
     * The identifier is accepted. A number that takes more than one way to get a code asks first how the user wants it;
     * otherwise the code goes out at once, with the spinner kept where it is.
     */
    private fun identified(state: SignupState, outcome: SignupOutcome.Identified): SignupUpdate {
        val (sending, draft) = when {
            // The server answered for this value, so the code Edit came from is no longer valid.
            state is SignupState.Form && state.sends(outcome.identifier) -> state.copy(leftScreen = null) to state.draft
            state is SignupState.Code && state.sendsNext(outcome.identifier) -> state to state.draft
            else -> return SignupUpdate(state)
        }
        val challenge = outcome.challenge
        if (challenge.deliveries.size > 1) {
            return SignupUpdate(SignupState.Delivery(outcome.identifier, challenge, draft), effect = state.notice())
        }
        return SignupUpdate(
            sending,
            listOf(SignupCommand.SendCode(outcome.identifier, challenge, challenge.firstDelivery)),
        )
    }

    private fun codeSent(state: SignupState, outcome: SignupOutcome.CodeSent): SignupUpdate = when {
        // The first code: on to the code screen, with the wait before another starting.
        state is SignupState.Form && state.sends(outcome.identifier) -> codeScreen(outcome, state.draft)

        // The first code, sent the way the user chose.
        state is SignupState.Delivery && state.isSubmitting && state.identifier == outcome.identifier ->
            codeScreen(outcome, state.draft)

        // The code for the next identifier typed, sent because the one before it was verified.
        state is SignupState.Code && state.sendsNext(outcome.identifier) ->
            codeScreen(outcome, state.draft).copy(effect = state.notice())

        // A resend: the same screen, with its error gone and the wait starting again. After a timeout the challenge is a
        // new one, and the code is no longer expired.
        state is SignupState.Code && state.phase == CodePhase.Resending && state.identifier == outcome.identifier ->
            codeScreen(
                state.copy(
                    challenge = outcome.challenge,
                    phase = CodePhase.Ready,
                    error = null,
                    resendSecondsLeft = RESEND_WAIT_SECONDS,
                    isExpired = false,
                ),
            )

        else -> SignupUpdate(state)
    }

    private fun codeScreen(outcome: SignupOutcome.CodeSent, draft: SignupDraft) =
        codeScreen(SignupState.Code(outcome.identifier, outcome.challenge, outcome.delivery, draft))

    private fun codeScreen(state: SignupState.Code) = SignupUpdate(state, listOf(SignupCommand.CountDownResend))

    private fun verified(state: SignupState, progress: SignupProgress): SignupUpdate {
        if (state !is SignupState.Code || state.phase != CodePhase.Verifying) return SignupUpdate(state)
        return when (progress) {
            // An account already existed for the identifier, so the server signed that user in.
            is SignupProgress.SignedIn ->
                SignupUpdate(SignupState.Authenticated, effect = SignupEffect.SignedIn(progress.credentials))
            is SignupProgress.Continue -> {
                val verified = state.draft.verified + state.identifier.kind
                planNext(state.copy(draft = state.draft.copy(next = progress.next, verified = verified)))
            }
        }
    }

    /**
     * What follows a verified code. The next identifier the user typed is sent by itself while the server still takes it.
     * With none left, the server's menu decides: the entry screen of a kind it asks for, or the account (the spinner
     * stays on Verify), or nothing this flow can do.
     */
    private fun planNext(code: SignupState.Code): SignupUpdate {
        val next = code.draft.next
        val held = code.nextHeld
        if (held == null && next is SignupNext.AskFor) {
            val entryKind = next.kinds.firstOrNull()
            // Nothing asked for, or the same kind again (the server not taking the code's own entry): nothing was verified
            // to announce.
            return SignupUpdate(
                SignupState.Form(code.draft, entryKind = entryKind),
                effect = code.notice().takeIf { entryKind != null && entryKind != code.identifier.kind },
            )
        }
        if (held == null) {
            val update = proceed(code.draft, from = code.copy(phase = CodePhase.Verifying, error = null))
            // The password or passkey screen follows a verified code, as the next identifier's screen does.
            return if (update.state is SignupState.Password || update.state is SignupState.Passkey) {
                update.copy(effect = code.notice())
            } else {
                update
            }
        }
        return SignupUpdate(
            code.copy(phase = CodePhase.SendingNext, error = null),
            listOf(SignupCommand.Identify(held)),
        )
    }

    private fun accountCreated(state: SignupState, outcome: SignupOutcome.AccountCreated): SignupUpdate {
        return if (state.isAccountOnItsWay) {
            SignupUpdate(SignupState.Authenticated, effect = SignupEffect.AccountCreated(outcome.credentials))
        } else {
            SignupUpdate(state)
        }
    }

    /**
     * A request from the form, delivery or code screen failed. What the user can fix stays on that screen with the
     * message under the field; what ends the sign-up goes full screen with "Start over"; anything else goes full screen
     * with "Try again", which returns to the screen as it was. The exception is a phone's code that timed out: the code
     * screen stays, and only a new code helps, as long as nothing else was verified, because a new code starts the
     * server's sign-up over and would lose it.
     */
    private fun requestFailed(state: SignupState, error: SignupError): SignupUpdate = when {
        state is SignupState.Form && state.isSubmitting -> {
            // A lost connection didn't reach the server, so the code Edit came from is still there.
            val settled = state.copy(isSubmitting = false, error = null)
            val sent = state.draft.pending.firstOrNull()
            failOn(error, settled) { fixable ->
                val fieldError = sent?.let { SignupFieldError(it.kind, fixable) }
                state.copy(isSubmitting = false, error = fieldError, leftScreen = null)
            }
        }

        state is SignupState.Delivery && state.isSubmitting -> {
            val settled = state.copy(isSubmitting = false, error = null)
            failOn(error, settled) {
                state.copy(isSubmitting = false, error = it)
            }
        }

        state is SignupState.Code && state.phase == CodePhase.SendingNext -> sendingNextFailed(state, error)

        state is SignupState.Code && state.phase != CodePhase.Ready -> {
            val settled = state.copy(phase = CodePhase.Ready, error = null)
            val recovers = state.identifier.kind.recoversExpiredCode && state.draft.verified.isEmpty()
            if (error == SignupError.CodeExpired && recovers) {
                SignupUpdate(settled.copy(isExpired = true, resendSecondsLeft = 0))
            } else {
                failOn(error, settled) {
                    state.copy(phase = CodePhase.Ready, error = it)
                }
            }
        }

        else -> SignupUpdate(state)
    }

    /**
     * Sending the next identifier failed after the code before it was accepted, which stays verified. What the user can
     * fix goes back to the form; "Try again" sends it again.
     */
    private fun sendingNextFailed(state: SignupState.Code, error: SignupError): SignupUpdate = SignupUpdate(
        when (error) {
            is SignupError.Fixable ->
                SignupState.Form(state.draft, error = state.nextHeld?.let { SignupFieldError(it.kind, error) })
            is SignupError.Transient -> SignupState.Failed(
                error,
                SignupRetry.ContinueAfterVerified(state),
            )
            else -> SignupState.Failed(error)
        },
    )

    private inline fun failOn(
        error: SignupError,
        settled: SignupState,
        stay: (SignupError.Fixable) -> SignupState,
    ): SignupUpdate = SignupUpdate(
        when (error) {
            is SignupError.Fixable -> stay(error)
            is SignupError.Transient -> SignupState.Failed(error, SignupRetry.ReturnTo(settled))
            else -> SignupState.Failed(error)
        },
    )

    /**
     * Creating the account failed. A lost connection keeps the sign-up where it is; the code isn't asked for again. That
     * holds while the SDK still has its session, which it doesn't once the server has made the account and only the
     * final token request failed: the retry then finds none and ends on "Start over", where signing up again with the
     * same email signs the user in.
     */
    private fun createFailed(state: SignupState, error: SignupError): SignupUpdate {
        if (!state.isAccountOnItsWay) return SignupUpdate(state)
        if (state is SignupState.Password) return passwordRefused(state, error)
        if (state is SignupState.Passkey) return passkeyRefused(state, error)
        val draft = when (state) {
            is SignupState.Creating -> state.draft
            is SignupState.Code -> state.draft
            else -> return SignupUpdate(state)
        }
        if (error == SignupError.PasswordRequired) {
            // The server listed no password but wants one: it is asked for, with no rules to show.
            val screen = SignupState.Password(draft.copy(needsPassword = true), emptyList(), isRequired = true)
            return SignupUpdate(screen, effect = state.notice())
        }
        val failed = when (error) {
            is SignupError.Transient -> SignupState.Failed(error, SignupRetry.CreateAccount(draft))
            // No password was sent, so there is nothing to leave out: the sign-up can't be finished.
            SignupError.PasswordNotAccepted -> SignupState.Failed(SignupError.Ended)
            else -> SignupState.Failed(error)
        }
        return SignupUpdate(failed)
    }

    // endregion

    /** A code may be checked: nothing is on its way, and this one hasn't timed out (only a new one helps then). */
    private val SignupState.Code.acceptsCode: Boolean
        get() = phase == CodePhase.Ready && !isExpired

    /** The code screen whose resend wait is running: the one on show, or the one an error screen will return to. */
    private val SignupState.waitingCode: SignupState.Code?
        get() = when (this) {
            is SignupState.Code -> this
            is SignupState.Failed -> (retry as? SignupRetry.ReturnTo)?.state as? SignupState.Code
            else -> null
        }

    private companion object {
        const val NOTHING_TO_DO = "The server asked for nothing this flow can give"
        const val LEFT_MIDWAY = "The screen went away while a request ran"
    }
}

private fun createAccount(draft: SignupDraft) =
    SignupUpdate(SignupState.Creating(draft), listOf(SignupCommand.CreateAccount()))

/**
 * The account is on its way: full screen, on the code screen whose code was the last one needed, or with a password or
 * a passkey. The passkey screen's sheet being up is not yet the account.
 */
private val SignupState.isAccountOnItsWay: Boolean
    get() = this is SignupState.Creating ||
        (this is SignupState.Code && phase == CodePhase.Verifying) ||
        (this is SignupState.Password && isSubmitting) ||
        (this is SignupState.Passkey && isSendingAccount)

/** A returned code screen goes on counting its wait down. */
private fun countdownIfWaiting(state: SignupState): List<SignupCommand> =
    if (state is SignupState.Code && state.resendSecondsLeft > 0) {
        listOf(SignupCommand.CountDownResend)
    } else {
        emptyList()
    }

/** The code screen Edit came from, back as it was, with what the form holds now and a fresh wait for a new code. */
private fun returnTo(left: SignupLeftScreen, draft: SignupDraft): SignupUpdate = when (left) {
    is SignupLeftScreen.Delivery -> SignupUpdate(SignupState.Delivery(left.identifier, left.challenge, draft))
    is SignupLeftScreen.Code -> {
        val code = SignupState.Code(
            left.identifier,
            left.challenge,
            left.delivery,
            draft,
            resendSecondsLeft = if (left.isExpired) 0 else RESEND_WAIT_SECONDS,
            isExpired = left.isExpired,
        )
        SignupUpdate(code, countdownIfWaiting(code))
    }
    is SignupLeftScreen.Password -> SignupUpdate(SignupState.Password(draft, left.rules, left.isRequired))
    is SignupLeftScreen.Passkey -> SignupUpdate(SignupState.Passkey(draft))
}

/** Nothing is left to verify, or what is [first] is the value this screen was left for. */
private fun SignupLeftScreen.isUnchangedBy(first: SignupIdentifier?): Boolean =
    first == null || identifier.isSameAs(first)

/** Continue sent [identifier], the first value still to verify. */
private fun SignupState.Form.sends(identifier: SignupIdentifier): Boolean =
    isSubmitting && draft.pending.firstOrNull()?.kind == identifier.kind

/** The code screen sent [identifier] by itself, after the code before it was verified. */
private fun SignupState.Code.sendsNext(identifier: SignupIdentifier): Boolean =
    phase == CodePhase.SendingNext && nextHeld?.kind == identifier.kind

/**
 * What the screen that follows a verified code says: that code's identifier was accepted. Only the code screen has
 * something verified; the form that sent a first value has not.
 */
private fun SignupState.notice(): SignupEffect.Verified? =
    (this as? SignupState.Code)?.let { SignupEffect.Verified(it.identifier.kind) }

/** The kinds the server will still take an entry for. */
private val SignupNext.askedFor: List<SignupKind>
    get() = when (this) {
        is SignupNext.AskFor -> kinds
        is SignupNext.ReadyToCreate -> stillAskedFor
        SignupNext.NothingToDo -> emptyList()
    }

/**
 * The next value the user typed that the server still takes, sent by itself once this screen's code is verified. Never
 * this screen's own identifier, which was sent already: the server asking for it again means it wants it typed again.
 */
private val SignupState.Code.nextHeld: SignupIdentifier?
    get() = draft.pending.firstOrNull { it.kind in draft.next.askedFor && it.kind != identifier.kind }
