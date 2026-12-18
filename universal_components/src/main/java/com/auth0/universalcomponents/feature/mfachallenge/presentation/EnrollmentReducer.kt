package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentRefusal
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor

/**
 * The rules of setting a factor up, kept apart from [MfaReducer]'s rules of being challenged, which hands over to it for
 * every state and input that belongs to a set-up. Each handler returns null for an input that is not about a set-up, so
 * the challenge's rules take it: the code typed for a new phone and its resend are checked like a challenge's.
 *
 * [options] are what the server lets the user set up that these screens can draw.
 */
internal class EnrollmentReducer(private val options: List<EnrollmentOption>) {

    val isSetUp: Boolean
        get() = options.isNotEmpty()

    /** The list always comes first, even with one option, so the user sees what is being set up before anything is asked. */
    fun start(): MfaUpdate = MfaUpdate(MfaState.ChooseEnrollment(options))

    fun handleIntent(state: MfaState, intent: MfaIntent): MfaUpdate? = when (intent) {
        is MfaIntent.SelectEnrollment -> selectEnrollment(state, intent.option)
        is MfaIntent.SubmitNumber -> submitNumber(state, intent)
        MfaIntent.Edit -> numberAgain(state)
        MfaIntent.CloseSheet -> closeSheet(state)
        MfaIntent.RetryRecoveryCode -> retryRecoveryCode(state)
        MfaIntent.Back -> if (state.belongsToSetUp) back(state) else null
        else -> null
    }

    fun handleOutcome(state: MfaState, outcome: MfaOutcome): MfaUpdate? = when (outcome) {
        is MfaOutcome.EnrollSent -> enrollSent(state, outcome)
        is MfaOutcome.EnrollRefused -> enrollRefused(state, outcome.refusal)
        MfaOutcome.RecoveryCodeRequired -> recoveryCodeRequired(state)
        is MfaOutcome.RecoveryCodeFetched -> recoveryCodeFetched(state, outcome.newCode)
        is MfaOutcome.RecoveryCodeFetchFailed -> recoveryCodeFetchFailed(state, outcome.error)
        // A resend that fails is the challenge's rule; only the first send of a set-up is ours.
        is MfaOutcome.SendFailed -> if (state.isSending) sendFailed(state, outcome.error) else null
        else -> null
    }

    private fun selectEnrollment(state: MfaState, option: EnrollmentOption): MfaUpdate =
        if (state is MfaState.ChooseEnrollment && option in options) {
            MfaUpdate(numberScreen(option))
        } else {
            MfaUpdate(state)
        }

    private fun numberScreen(option: EnrollmentOption): MfaState = when (option) {
        EnrollmentOption.Phone -> MfaState.EnrollNumber()
    }

    /**
     * A number that can't work is refused here and never sent; the one sent is the cleaned one, so Edit shows what went out.
     */
    private fun submitNumber(state: MfaState, intent: MfaIntent.SubmitNumber): MfaUpdate {
        if (state !is MfaState.EnrollNumber || state.phase != EnrollPhase.Ready) return MfaUpdate(state)
        val number = intent.number.toInternationalFormat()
            ?: return MfaUpdate(state.copy(error = NumberError.Invalid, requestError = null))
        val sending = state.copy(
            number = number,
            country = intent.country,
            phase = EnrollPhase.Sending,
            error = null,
            requestError = null,
        )
        return MfaUpdate(sending, listOf(MfaCommand.EnrollPhone(number)))
    }

    /** Edit returns to the number with what was typed kept. */
    private fun numberAgain(state: MfaState): MfaUpdate =
        if (state is MfaState.CodeEntry && state.phase == CodePhase.Ready && state.factor is MfaFactor.EnrolledPhone) {
            MfaUpdate(state.factor.toNumberScreen())
        } else {
            MfaUpdate(state)
        }

    /**
     * The sheet over the list was closed by the user. The number and the code are one set-up in one sheet, so closing it
     * from either goes straight back to the list (two steps from the code, where Back goes one). With a request on its way
     * it does nothing.
     */
    private fun closeSheet(state: MfaState): MfaUpdate =
        if (state.isSheetOpen) MfaUpdate(MfaState.ChooseEnrollment(options)) else MfaUpdate(state)

    /**
     * Back goes one step: from the code to the number, from the number to the list. It never leaves a request half-sent:
     * with one on its way it does nothing, and the recovery code is not gone back from.
     */
    private fun back(state: MfaState): MfaUpdate = when {
        state is MfaState.ChooseEnrollment -> MfaUpdate(state, effect = MfaEffect.Restart)
        state is MfaState.CodeEntry && state.factor is MfaFactor.EnrolledPhone && state.isSheetOpen ->
            MfaUpdate(state.factor.toNumberScreen())
        state.isSheetOpen -> MfaUpdate(MfaState.ChooseEnrollment(options))
        else -> MfaUpdate(state)
    }

    /**
     * The first send opens the code step; a resend replaces what the code step says. Resend is always on offer: an expired
     * code needs it, and a send the server won't take comes back as a refusal of its own.
     */
    private fun enrollSent(state: MfaState, sent: MfaOutcome.EnrollSent): MfaUpdate {
        val resend = CodeResend(isOffered = true, secondsLeft = MfaReducer.RESEND_COOLDOWN_SECONDS)
        val countdown = listOf(MfaCommand.CountDownResend)
        return when {
            state is MfaState.EnrollNumber && state.phase == EnrollPhase.Sending -> {
                val phone = MfaFactor.EnrolledPhone(state.number, state.country, sent.maskedNumber)
                // A set-up is the one factor in a round of its own, so there is nothing to switch to.
                val round = MfaRound(number = 1, factors = listOf(phone))
                MfaUpdate(MfaState.CodeEntry(round, phone, CodePhase.Ready, resend), countdown)
            }

            state is MfaState.CodeEntry && state.phase == CodePhase.Resending && state.factor is MfaFactor.EnrolledPhone ->
                MfaUpdate(
                    state.copy(
                        factor = state.factor.copy(maskedNumber = sent.maskedNumber),
                        phase = CodePhase.Ready,
                        resend = resend,
                        isWrongCode = false,
                        requestError = null,
                        isCodeExpired = false,
                    ),
                    countdown,
                )

            else -> MfaUpdate(state)
        }
    }

    /** A refusal keeps the set-up open, on the number or where the user is. */
    private fun enrollRefused(state: MfaState, refusal: EnrollmentRefusal): MfaUpdate = when {
        state is MfaState.EnrollNumber && state.phase == EnrollPhase.Sending ->
            MfaUpdate(state.copy(phase = EnrollPhase.Ready, error = refusal.toNumberError()))

        state is MfaState.CodeEntry && state.phase == CodePhase.Resending && state.factor is MfaFactor.EnrolledPhone ->
            if (refusal == EnrollmentRefusal.TooManyRequests) {
                // As for a challenge: a code that has expired opens Resend at once, whatever the limit.
                val wait = if (state.isCodeExpired) 0 else MfaReducer.RESEND_COOLDOWN_SECONDS
                MfaUpdate(
                    state.copy(
                        phase = CodePhase.Ready,
                        resend = CodeResend(isOffered = true, secondsLeft = wait),
                        requestError = MfaError.TooManyAttempts(),
                    ),
                    if (wait > 0) listOf(MfaCommand.CountDownResend) else emptyList(),
                )
            } else {
                // The number was already taken once, so a refusal of it now is not something the user can fix here.
                fail(MfaError.Unexpected())
            }

        else -> MfaUpdate(state)
    }

    /** No answer keeps the number on show, so the user can tap again; anything else ends the set-up. */
    private fun sendFailed(state: MfaState, error: MfaError): MfaUpdate = when {
        error !is MfaError.Network -> fail(error)
        state is MfaState.EnrollNumber -> MfaUpdate(state.copy(phase = EnrollPhase.Ready, requestError = error))
        else -> MfaUpdate(state)
    }

    /** The code was accepted, so Continue keeps spinning until the recovery code is here: no screen comes between. */
    private fun recoveryCodeRequired(state: MfaState): MfaUpdate =
        if (state.isVerifyingNewPhone) MfaUpdate(state, listOf(MfaCommand.StartRecoveryCode)) else MfaUpdate(state)

    private fun recoveryCodeFetched(state: MfaState, newCode: String): MfaUpdate {
        val round = state.roundAwaitingRecoveryCode ?: return MfaUpdate(state)
        return MfaUpdate(MfaState.SaveRecoveryCode(round, newCode, isSetUp = true))
    }

    /**
     * A lost connection, or a server that could not answer, keeps the set-up where it is, and the sheet says which: the
     * phone is already set up and no code was shown, so asking again loses nothing, and the SDK keeps its session through
     * both. Any other failure ends the set-up, as nothing here can put it right; so does a session that has ended, which
     * a second ask would only find out.
     */
    private fun recoveryCodeFetchFailed(state: MfaState, error: MfaError): MfaUpdate {
        val round = state.roundAwaitingRecoveryCode ?: return MfaUpdate(state)
        val cause = when (error) {
            is MfaError.Network -> MfaState.RecoveryCodeMissing.Cause.NoConnection
            is MfaError.Unexpected -> MfaState.RecoveryCodeMissing.Cause.ServerFailed
            else -> return fail(error)
        }
        return MfaUpdate(MfaState.RecoveryCodeMissing(round, cause = cause))
    }

    /** "Try again" asks for the code once more; a second tap while that is on its way does nothing. */
    private fun retryRecoveryCode(state: MfaState): MfaUpdate =
        if (state is MfaState.RecoveryCodeMissing && !state.isRetrying) {
            MfaUpdate(state.copy(isRetrying = true), listOf(MfaCommand.StartRecoveryCode))
        } else {
            MfaUpdate(state)
        }

    /**
     * A plus and 7 to 15 digits, the first not 0, once the usual separators are dropped; null for anything else. The SDK
     * sends the number as it is, so this is the one place that decides whether it can work. A number copied from Contacts
     * or a message can carry spaces of any kind (a no-break space, say), dashes of any kind and hidden direction marks, so
     * those go too.
     */
    private fun String.toInternationalFormat(): String? =
        filterNot { it.isSeparator() }.takeIf { INTERNATIONAL_NUMBER.matches(it) }

    private fun Char.isSeparator(): Boolean =
        isWhitespace() || this in NUMBER_SEPARATORS || category == CharCategory.DASH_PUNCTUATION ||
            category == CharCategory.FORMAT

    private fun fail(error: MfaError) = MfaUpdate(MfaState.Failed(error), effect = MfaEffect.Failed(error))

    private fun EnrollmentRefusal.toNumberError() = when (this) {
        EnrollmentRefusal.InvalidPhone -> NumberError.Invalid
        EnrollmentRefusal.TooManyRequests -> NumberError.TooManyRequests
    }

    private fun MfaFactor.EnrolledPhone.toNumberScreen() = MfaState.EnrollNumber(number, country)

    private val MfaState.isSending: Boolean
        get() = this is MfaState.EnrollNumber && phase == EnrollPhase.Sending

    private val MfaState.isVerifyingNewPhone: Boolean
        get() = this is MfaState.CodeEntry && factor is MfaFactor.EnrolledPhone && phase == CodePhase.Verifying

    /** The round of a set-up whose recovery code is on its way: the right code is being let through, or asked for again. */
    private val MfaState.roundAwaitingRecoveryCode: MfaRound?
        get() = when {
            this is MfaState.CodeEntry && isVerifyingNewPhone -> round
            this is MfaState.RecoveryCodeMissing && isRetrying -> round
            else -> null
        }

    private companion object {
        const val NUMBER_SEPARATORS = "()-."
        val INTERNATIONAL_NUMBER = Regex("^\\+[1-9][0-9]{6,14}\$")
    }
}

/**
 * The state belongs to a set-up: its list, its number, the code of the phone being set up, or the recovery code after it
 * (on show, or still to come).
 */
private val MfaState.belongsToSetUp: Boolean
    get() = this is MfaState.ChooseEnrollment || this is MfaState.EnrollNumber || this is MfaState.RecoveryCodeMissing ||
        (this is MfaState.CodeEntry && factor is MfaFactor.EnrolledPhone) || (this is MfaState.SaveRecoveryCode && isSetUp)

/**
 * Back does something in a set-up: the list leaves it, an idle sheet steps back, and the error screen is left. It does
 * nothing while a request is on its way, or on the recovery code, which can't be gone back from, so a Back arrow that
 * shows it as available would only mislead.
 */
internal val MfaState.isBackAvailable: Boolean
    get() = this is MfaState.ChooseEnrollment || this is MfaState.Failed || isSheetOpen

/**
 * A set-up sheet is open and idle: nothing is on its way, so it may be closed or stepped back from. A code that goes out
 * again is on its way too: leaving then, and setting up again, could send a second text while the first is in flight.
 */
private val MfaState.isSheetOpen: Boolean
    get() = when (this) {
        is MfaState.EnrollNumber -> phase == EnrollPhase.Ready
        is MfaState.CodeEntry -> phase == CodePhase.Ready && factor is MfaFactor.EnrolledPhone
        else -> false
    }
