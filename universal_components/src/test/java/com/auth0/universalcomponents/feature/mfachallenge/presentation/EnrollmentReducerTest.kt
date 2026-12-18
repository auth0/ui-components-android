package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentRefusal
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import org.junit.Test

class EnrollmentReducerTest {

    private val reducer = MfaReducer(emptyList(), listOf(EnrollmentOption.Phone))

    // region the list

    @Test
    fun `start - one set-up - still shows the list first`() {
        assertThat(reducer.start().state).isEqualTo(MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone)))
        assertThat(reducer.start().commands).isEmpty()
    }

    @Test
    fun `start - nothing to set up - the challenge starts as before`() {
        val update = MfaReducer(listOf(MfaFactor.RecoveryCode)).start()

        assertThat(update.state).isInstanceOf(MfaState.CodeEntry::class.java)
    }

    @Test
    fun `list - choosing the phone - opens the number with nothing typed`() {
        assertThat(reducer.numberScreen()).isEqualTo(MfaState.EnrollNumber())
    }

    @Test
    fun `list - a set-up the server did not offer - is ignored`() {
        val offered = MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone))
        val none = MfaReducer(emptyList(), emptyList())

        assertThat(none.handleIntent(offered, MfaIntent.SelectEnrollment(EnrollmentOption.Phone)).state)
            .isEqualTo(offered)
    }

    // endregion

    // region the number

    @Test
    fun `number - Continue - sends the code and keeps the number`() {
        val update = reducer.submit(reducer.numberScreen())

        assertThat(update.state).isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY, EnrollPhase.Sending))
        assertThat(update.commands).containsExactly(MfaCommand.EnrollPhone(NUMBER))
    }

    @Test
    fun `number - one that can not work - is refused here and sends nothing`() {
        val number = reducer.numberScreen()

        listOf("", "  ", "5551230000", "+", "+0555123000", "+1234", "+1555123000012345", "+1 555 abc 0000", "call me")
            .forEach { typed ->
                val update = reducer.handleIntent(number, MfaIntent.SubmitNumber(typed, COUNTRY))

                assertThat(update.state).isEqualTo(MfaState.EnrollNumber(error = NumberError.Invalid))
                assertThat(update.commands).isEmpty()
            }
    }

    @Test
    fun `number - typed with spaces and brackets - is sent cleaned, and kept as sent`() {
        val typed = MfaIntent.SubmitNumber(" +1 (415) 555-0123 ", COUNTRY)

        val update = reducer.handleIntent(reducer.numberScreen(), typed)

        assertThat(update.state).isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY, EnrollPhase.Sending))
        assertThat(update.commands).containsExactly(MfaCommand.EnrollPhone(NUMBER))
    }

    @Test
    fun `number - copied with other spaces, dashes, dots or direction marks - is sent cleaned all the same`() {
        val noBreakSpace = Char(0x00A0)
        val narrowNoBreakSpace = Char(0x202F)
        val nonBreakingHyphen = Char(0x2011)
        val leftToRightMark = Char(0x200E)
        listOf(
            "+1${noBreakSpace}415${noBreakSpace}555${noBreakSpace}0123",
            "+1${narrowNoBreakSpace}415${narrowNoBreakSpace}555${narrowNoBreakSpace}0123",
            "$leftToRightMark+1${nonBreakingHyphen}415${nonBreakingHyphen}555${nonBreakingHyphen}0123",
            "+1.415.555.0123",
        ).forEach { typed ->
            val update = reducer.handleIntent(reducer.numberScreen(), MfaIntent.SubmitNumber(typed, COUNTRY))

            assertThat(update.commands).containsExactly(MfaCommand.EnrollPhone(NUMBER))
        }
    }

    @Test
    fun `number - a second Continue while it is sending - is ignored`() {
        val sending = reducer.submit(reducer.numberScreen()).state

        assertThat(reducer.submit(sending).commands).isEmpty()
    }

    @Test
    fun `sent - opens the code step on the server's masked number and sends nothing more`() {
        val sending = reducer.submit(reducer.numberScreen()).state

        val update = reducer.handleOutcome(sending, MfaOutcome.EnrollSent(MASKED))

        val code = update.state as MfaState.CodeEntry
        assertThat(code.factor).isEqualTo(MfaFactor.EnrolledPhone(NUMBER, COUNTRY, MASKED))
        assertThat(code.round.canSwitch).isFalse()
        assertThat(code.resend)
            .isEqualTo(CodeResend(isOffered = true, secondsLeft = MfaReducer.RESEND_COOLDOWN_SECONDS))
        assertThat(update.commands).containsExactly(MfaCommand.CountDownResend)
    }

    @Test
    fun `sent - an answer when no number is on its way - is dropped`() {
        val list = reducer.start().state

        assertThat(reducer.handleOutcome(list, MfaOutcome.EnrollSent(MASKED)).state).isEqualTo(list)
    }

    @Test
    fun `sent - an answer when the code step is not waiting for one - is dropped`() {
        val code = reducer.codeScreen()

        assertThat(reducer.handleOutcome(code, MfaOutcome.EnrollSent("+1415*****99")).state).isEqualTo(code)
    }

    @Test
    fun `refused number - back on the number, with it kept and the line showing`() {
        val sending = reducer.submit(reducer.numberScreen()).state

        val update = reducer.handleOutcome(sending, MfaOutcome.EnrollRefused(EnrollmentRefusal.InvalidPhone))

        assertThat(update.state).isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY, error = NumberError.Invalid))
        assertThat(update.effect).isNull()
    }

    @Test
    fun `too many requests - stays on the number, ready to try again later`() {
        val sending = reducer.submit(reducer.numberScreen()).state

        val update = reducer.handleOutcome(sending, MfaOutcome.EnrollRefused(EnrollmentRefusal.TooManyRequests))

        assertThat(update.state)
            .isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY, error = NumberError.TooManyRequests))
        assertThat(update.effect).isNull()
    }

    @Test
    fun `a new try - clears what the server said about the last one`() {
        val refused = MfaState.EnrollNumber(
            NUMBER,
            COUNTRY,
            error = NumberError.Invalid,
            requestError = MfaError.Network(),
        )

        val update = reducer.submit(refused)

        assertThat(update.state).isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY, EnrollPhase.Sending))
    }

    @Test
    fun `no answer to the send - stays on the number, which is still good`() {
        val sending = reducer.submit(reducer.numberScreen()).state
        val lost = MfaError.Network()

        val update = reducer.handleOutcome(sending, MfaOutcome.SendFailed(lost))

        assertThat(update.state).isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY, requestError = lost))
        assertThat(update.effect).isNull()
    }

    @Test
    fun `too many authenticators - ends the set-up`() {
        val sending = reducer.submit(reducer.numberScreen()).state
        val error = MfaError.TooManyAuthenticators()

        val update = reducer.handleOutcome(sending, MfaOutcome.SendFailed(error))

        assertThat(update.state).isEqualTo(MfaState.Failed(error))
        assertThat(update.effect).isEqualTo(MfaEffect.Failed(error))
    }

    @Test
    fun `an ending the server decides - ends the set-up whatever it is`() {
        listOf(MfaError.TokenInvalid(), MfaError.Rejected(), MfaError.Unexpected()).forEach { error ->
            val sending = reducer.submit(reducer.numberScreen()).state

            val update = reducer.handleOutcome(sending, MfaOutcome.SendFailed(error))

            assertThat(update.effect).isEqualTo(MfaEffect.Failed(error))
        }
    }

    // endregion

    // region leaving a sheet

    @Test
    fun `back - from the list - leaves MFA`() {
        val list = reducer.start().state

        assertThat(reducer.handleIntent(list, MfaIntent.Back).effect).isEqualTo(MfaEffect.Restart)
    }

    @Test
    fun `back - from the number - returns to the list`() {
        assertThat(reducer.handleIntent(reducer.numberScreen(), MfaIntent.Back).state)
            .isEqualTo(MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone)))
    }

    @Test
    fun `back - while a send is on its way - does nothing`() {
        val sending = reducer.submit(reducer.numberScreen()).state

        assertThat(reducer.handleIntent(sending, MfaIntent.Back)).isEqualTo(MfaUpdate(sending))
    }

    @Test
    fun `back - from the code - returns to the number as it was typed`() {
        assertThat(reducer.handleIntent(reducer.codeScreen(), MfaIntent.Back).state)
            .isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY))
    }

    @Test
    fun `back - while a code is being checked - does nothing`() {
        val verifying = reducer.verifyingCode()

        assertThat(reducer.handleIntent(verifying, MfaIntent.Back)).isEqualTo(MfaUpdate(verifying))
    }

    @Test
    fun `edit - from the code - returns to the number as it was typed`() {
        assertThat(reducer.handleIntent(reducer.codeScreen(), MfaIntent.Edit).state)
            .isEqualTo(MfaState.EnrollNumber(NUMBER, COUNTRY))
    }

    @Test
    fun `edit - while a code is being checked or sent again - does nothing`() {
        val code = reducer.codeScreen() as MfaState.CodeEntry

        listOf(CodePhase.Verifying, CodePhase.Resending).forEach { phase ->
            val busy = code.copy(phase = phase)

            assertThat(reducer.handleIntent(busy, MfaIntent.Edit)).isEqualTo(MfaUpdate(busy))
        }
    }

    @Test
    fun `close - the number or the code - returns to the list`() {
        listOf(reducer.numberScreen(), reducer.codeScreen()).forEach { open ->
            assertThat(reducer.handleIntent(open, MfaIntent.CloseSheet).state)
                .isEqualTo(MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone)))
        }
    }

    @Test
    fun `close - while a number or a code is being checked, or with no sheet open - does nothing`() {
        val code = reducer.codeScreen() as MfaState.CodeEntry
        val busy = listOf(
            reducer.submit(reducer.numberScreen()).state,
            code.copy(phase = CodePhase.Verifying),
            reducer.start().state,
        )

        busy.forEach { state ->
            assertThat(reducer.handleIntent(state, MfaIntent.CloseSheet)).isEqualTo(MfaUpdate(state))
        }
    }

    @Test
    fun `close, back and edit - while a code is being sent again - do nothing, so no second text can start from the list`() {
        val resending = (reducer.codeScreen() as MfaState.CodeEntry).copy(phase = CodePhase.Resending)

        listOf(MfaIntent.CloseSheet, MfaIntent.Back, MfaIntent.Edit).forEach { leave ->
            assertThat(reducer.handleIntent(resending, leave)).isEqualTo(MfaUpdate(resending))
        }
        // The answer is still waited for, and lands on the code step.
        val sent = reducer.handleOutcome(resending, MfaOutcome.EnrollSent(MASKED)).state as MfaState.CodeEntry
        assertThat(sent.phase).isEqualTo(CodePhase.Ready)
    }

    @Test
    fun `close - once the code is sent again - returns to the list as before`() {
        val resent = (reducer.codeScreen() as MfaState.CodeEntry).copy(phase = CodePhase.Resending)
        val ready = reducer.handleOutcome(resent, MfaOutcome.EnrollSent(MASKED)).state

        assertThat(reducer.handleIntent(ready, MfaIntent.CloseSheet).state)
            .isEqualTo(MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone)))
    }

    @Test
    fun `close - the number can be chosen again from the list`() {
        val list = reducer.handleIntent(reducer.numberScreen(), MfaIntent.CloseSheet).state

        assertThat(reducer.handleIntent(list, MfaIntent.SelectEnrollment(EnrollmentOption.Phone)).state)
            .isEqualTo(MfaState.EnrollNumber())
    }

    // endregion

    // region the code

    @Test
    fun `code - six digits - are checked`() {
        val update = reducer.handleIntent(reducer.codeScreen(), MfaIntent.SubmitCode("123456"))

        assertThat(update.commands.single()).isInstanceOf(MfaCommand.VerifyCode::class.java)
        assertThat((update.state as MfaState.CodeEntry).phase).isEqualTo(CodePhase.Verifying)
    }

    @Test
    fun `code - one that has run out - stays on the code step and opens Resend at once`() {
        val checking = reducer.handleIntent(reducer.codeScreen(), MfaIntent.SubmitCode("123456")).state

        val update = reducer.handleOutcome(checking, MfaOutcome.CodeFailed(MfaError.TokenExpired()))

        val code = update.state as MfaState.CodeEntry
        assertThat(code.isCodeExpired).isTrue()
        assertThat(code.phase).isEqualTo(CodePhase.Ready)
        assertThat(code.resend).isEqualTo(CodeResend(isOffered = true, secondsLeft = 0))
        assertThat(update.effect).isNull()
    }

    @Test
    fun `code - not six digits - is not sent`() {
        val code = reducer.codeScreen()

        assertThat(reducer.handleIntent(code, MfaIntent.SubmitCode("12345")).commands).isEmpty()
    }

    @Test
    fun `code - wrong - stays on the code, and the next one can still sign in`() {
        val verifying = (reducer.codeScreen() as MfaState.CodeEntry).copy(phase = CodePhase.Verifying)

        val wrong = reducer.handleOutcome(verifying, MfaOutcome.CodeRejected).state as MfaState.CodeEntry
        val credentials = mockk<Credentials>()
        val signedIn = reducer.handleOutcome(wrong.copy(phase = CodePhase.Verifying), MfaOutcome.SignedIn(credentials))

        assertThat(wrong.isWrongCode).isTrue()
        assertThat(signedIn.effect).isEqualTo(MfaEffect.Authenticated(credentials))
    }

    @Test
    fun `resend - texts the same number again`() {
        val update = reducer.handleIntent(reducer.codeScreen(resendAfter = 0), MfaIntent.Resend)

        assertThat(update.commands).containsExactly(MfaCommand.EnrollPhone(NUMBER))
        assertThat((update.state as MfaState.CodeEntry).phase).isEqualTo(CodePhase.Resending)
    }

    @Test
    fun `resend - before the wait is over - does nothing`() {
        val code = reducer.codeScreen(resendAfter = 20)

        assertThat(reducer.handleIntent(code, MfaIntent.Resend).commands).isEmpty()
    }

    @Test
    fun `resend - sent again - starts the wait over and clears the wrong code`() {
        val shown = reducer.codeScreen() as MfaState.CodeEntry
        val resending = shown.copy(phase = CodePhase.Resending, isWrongCode = true)

        val update = reducer.handleOutcome(resending, MfaOutcome.EnrollSent("+1415*****99"))

        val code = update.state as MfaState.CodeEntry
        assertThat(code.phase).isEqualTo(CodePhase.Ready)
        assertThat(code.isWrongCode).isFalse()
        assertThat((code.factor as MfaFactor.EnrolledPhone).maskedNumber).isEqualTo("+1415*****99")
        assertThat(update.commands).containsExactly(MfaCommand.CountDownResend)
    }

    @Test
    fun `resend - too many requests - stays on the code with the line`() {
        val resending = reducer.handleIntent(reducer.codeScreen(resendAfter = 0), MfaIntent.Resend).state

        val update = reducer.handleOutcome(resending, MfaOutcome.EnrollRefused(EnrollmentRefusal.TooManyRequests))

        val code = update.state as MfaState.CodeEntry
        assertThat(code.requestError).isInstanceOf(MfaError.TooManyAttempts::class.java)
        assertThat(code.phase).isEqualTo(CodePhase.Ready)
        assertThat(update.effect).isNull()
    }

    @Test
    fun `resend - too many requests with the code expired - opens Resend at once`() {
        val expired = (reducer.codeScreen(resendAfter = 0) as MfaState.CodeEntry).copy(isCodeExpired = true)
        val resending = reducer.handleIntent(expired, MfaIntent.Resend).state

        val update = reducer.handleOutcome(resending, MfaOutcome.EnrollRefused(EnrollmentRefusal.TooManyRequests))

        assertThat((update.state as MfaState.CodeEntry).resend).isEqualTo(CodeResend(isOffered = true, secondsLeft = 0))
        assertThat(update.commands).isEmpty()
    }

    @Test
    fun `resend - a number the server now refuses - ends the set-up`() {
        val resending = reducer.handleIntent(reducer.codeScreen(resendAfter = 0), MfaIntent.Resend).state

        val update = reducer.handleOutcome(resending, MfaOutcome.EnrollRefused(EnrollmentRefusal.InvalidPhone))

        assertThat(update.effect).isInstanceOf(MfaEffect.Failed::class.java)
    }

    @Test
    fun `resend - no answer - is the challenge's rule, so the code stays`() {
        val resending = reducer.handleIntent(reducer.codeScreen(resendAfter = 0), MfaIntent.Resend).state

        val update = reducer.handleOutcome(resending, MfaOutcome.SendFailed(MfaError.Network()))

        assertThat(update.state).isInstanceOf(MfaState.CodeEntry::class.java)
        assertThat(update.effect).isNull()
    }

    // endregion

    // region the recovery code

    @Test
    fun `recovery code next - while the code is being checked - asks for it and keeps verifying`() {
        val verifying = (reducer.codeScreen() as MfaState.CodeEntry).copy(phase = CodePhase.Verifying)

        val update = reducer.handleOutcome(verifying, MfaOutcome.RecoveryCodeRequired)

        assertThat(update.state).isEqualTo(verifying)
        assertThat(update.commands).containsExactly(MfaCommand.StartRecoveryCode)
    }

    @Test
    fun `recovery code next - for a screen the user has left - asks for nothing`() {
        listOf(reducer.codeScreen(), reducer.numberScreen(), reducer.start().state).forEach { state ->
            assertThat(reducer.handleOutcome(state, MfaOutcome.RecoveryCodeRequired)).isEqualTo(MfaUpdate(state))
        }
    }

    @Test
    fun `recovery code - fetched - is shown to save, in the set-up's sheet`() {
        val verifying = reducer.verifyingCode()

        val update = reducer.handleOutcome(verifying, MfaOutcome.RecoveryCodeFetched(NEW_CODE))

        assertThat(update.state).isEqualTo(MfaState.SaveRecoveryCode(verifying.round, NEW_CODE, isSetUp = true))
        assertThat(update.commands).isEmpty()
        assertThat(update.effect).isNull()
    }

    @Test
    fun `recovery code - fetched for a screen the user has left - is dropped`() {
        listOf(reducer.codeScreen(), reducer.numberScreen()).forEach { state ->
            val update = reducer.handleOutcome(state, MfaOutcome.RecoveryCodeFetched(NEW_CODE))

            assertThat(update).isEqualTo(MfaUpdate(state))
        }
    }

    @Test
    fun `recovery code - not fetched, the connection lost - keeps the set-up on a sheet that says so, with nothing lost`() {
        val verifying = reducer.verifyingCode()

        val update = reducer.handleOutcome(verifying, MfaOutcome.RecoveryCodeFetchFailed(MfaError.Network()))

        assertThat(update.state).isEqualTo(MfaState.RecoveryCodeMissing(verifying.round))
        assertThat(update.commands).isEmpty()
        assertThat(update.effect).isNull()
    }

    @Test
    fun `recovery code - not fetched, any other reason - ends the set-up`() {
        listOf(MfaError.TokenInvalid(), MfaError.TooManyAttempts()).forEach { error ->
            val update = reducer.handleOutcome(reducer.verifyingCode(), MfaOutcome.RecoveryCodeFetchFailed(error))

            assertThat(update.state).isEqualTo(MfaState.Failed(error))
            assertThat(update.effect).isEqualTo(MfaEffect.Failed(error))
        }
    }

    @Test
    fun `recovery code - not fetched, the server could not answer - keeps the set-up, and says it was not the connection`() {
        val verifying = reducer.verifyingCode()

        val update = reducer.handleOutcome(verifying, MfaOutcome.RecoveryCodeFetchFailed(MfaError.Unexpected()))

        assertThat(update.state)
            .isEqualTo(MfaState.RecoveryCodeMissing(verifying.round, cause = SERVER_FAILED))
        assertThat(update.effect).isNull()
    }

    @Test
    fun `recovery code - asked for again, the cause can change - the connection lost, then the server failing, then the session gone`() {
        val retrying = reducer.missingCode().copy(isRetrying = true)

        val noConnection = reducer.handleOutcome(retrying, MfaOutcome.RecoveryCodeFetchFailed(MfaError.Network()))
        val serverFailed = reducer.handleOutcome(retrying, MfaOutcome.RecoveryCodeFetchFailed(MfaError.Unexpected()))
        val ended = reducer.handleOutcome(retrying, MfaOutcome.RecoveryCodeFetchFailed(MfaError.TokenInvalid()))

        assertThat(noConnection.state).isEqualTo(MfaState.RecoveryCodeMissing(retrying.round))
        assertThat(serverFailed.state)
            .isEqualTo(MfaState.RecoveryCodeMissing(retrying.round, cause = SERVER_FAILED))
        assertThat(ended.state).isInstanceOf(MfaState.Failed::class.java)
        assertThat(ended.effect).isInstanceOf(MfaEffect.Failed::class.java)
    }

    @Test
    fun `recovery code - not fetched, for a screen the user has left - is dropped`() {
        listOf(reducer.codeScreen(), reducer.missingCode()).forEach { state ->
            assertThat(reducer.handleOutcome(state, MfaOutcome.RecoveryCodeFetchFailed(MfaError.Network())))
                .isEqualTo(MfaUpdate(state))
            assertThat(reducer.handleOutcome(state, MfaOutcome.RecoveryCodeFetched(NEW_CODE)))
                .isEqualTo(MfaUpdate(state))
        }
    }

    @Test
    fun `recovery code - Try again - asks once more, and a second tap while that is on its way does nothing`() {
        val missing = reducer.missingCode()

        val update = reducer.handleIntent(missing, MfaIntent.RetryRecoveryCode)
        val again = reducer.handleIntent(update.state, MfaIntent.RetryRecoveryCode)

        assertThat(update.state).isEqualTo(missing.copy(isRetrying = true))
        assertThat(update.commands).containsExactly(MfaCommand.StartRecoveryCode)
        assertThat(again).isEqualTo(MfaUpdate(update.state))
    }

    @Test
    fun `recovery code - Try again - when no code is missing - does nothing`() {
        val others = listOf(reducer.start().state, reducer.numberScreen(), reducer.codeScreen(), reducer.savingCode())

        others.forEach { state ->
            assertThat(reducer.handleIntent(state, MfaIntent.RetryRecoveryCode)).isEqualTo(MfaUpdate(state))
        }
    }

    @Test
    fun `recovery code - asked for again and fetched - is shown to save`() {
        val retrying = reducer.missingCode().copy(isRetrying = true)

        val update = reducer.handleOutcome(retrying, MfaOutcome.RecoveryCodeFetched(NEW_CODE))

        assertThat(update.state).isEqualTo(MfaState.SaveRecoveryCode(retrying.round, NEW_CODE, isSetUp = true))
        assertThat(update.effect).isNull()
    }

    @Test
    fun `recovery code - asked for again and the connection lost again - is missing again, for another try`() {
        val retrying = reducer.missingCode().copy(isRetrying = true)

        val update = reducer.handleOutcome(retrying, MfaOutcome.RecoveryCodeFetchFailed(MfaError.Network()))

        assertThat(update.state).isEqualTo(MfaState.RecoveryCodeMissing(retrying.round))
        assertThat(update.effect).isNull()
    }

    @Test
    fun `recovery code - asked for again and refused for any other reason - ends the set-up`() {
        val retrying = reducer.missingCode().copy(isRetrying = true)
        val error = MfaError.TokenInvalid()

        val update = reducer.handleOutcome(retrying, MfaOutcome.RecoveryCodeFetchFailed(error))

        assertThat(update.state).isEqualTo(MfaState.Failed(error))
        assertThat(update.effect).isEqualTo(MfaEffect.Failed(error))
    }

    @Test
    fun `recovery code - missing - Back, close and Edit do nothing, and Cancel leaves`() {
        listOf(reducer.missingCode(), reducer.missingCode().copy(isRetrying = true)).forEach { missing ->
            listOf(MfaIntent.Back, MfaIntent.CloseSheet, MfaIntent.Edit).forEach { intent ->
                assertThat(reducer.handleIntent(missing, intent)).isEqualTo(MfaUpdate(missing))
            }
            assertThat(reducer.handleIntent(missing, MfaIntent.Cancel).effect).isEqualTo(MfaEffect.Restart)
        }
    }

    @Test
    fun `back arrow - is available on the list, an idle sheet and the error screen`() {
        listOf(
            reducer.start().state,
            reducer.numberScreen(),
            reducer.codeScreen(),
            MfaState.Failed(MfaError.Unexpected()),
        ).forEach { state ->
            assertThat(state.isBackAvailable).isTrue()
        }
    }

    @Test
    fun `back arrow - is not available while a request is on its way, or on the recovery code`() {
        val code = reducer.codeScreen() as MfaState.CodeEntry
        listOf(
            reducer.submit(reducer.numberScreen()).state,
            code.copy(phase = CodePhase.Verifying),
            code.copy(phase = CodePhase.Resending),
            reducer.savingCode(),
            reducer.savingCode().copy(isConfirming = true),
            reducer.missingCode(),
            reducer.missingCode().copy(isRetrying = true),
        ).forEach { state ->
            assertThat(state.isBackAvailable).isFalse()
        }
    }

    @Test
    fun `recovery code - Back, close and Edit - do nothing, as the code is not gone back from`() {
        val save = reducer.savingCode()

        listOf(MfaIntent.Back, MfaIntent.CloseSheet, MfaIntent.Edit).forEach { intent ->
            assertThat(reducer.handleIntent(save, intent)).isEqualTo(MfaUpdate(save))
        }
    }

    @Test
    fun `recovery code - Cancel - leaves, and the code is lost`() {
        val update = reducer.handleIntent(reducer.savingCode(), MfaIntent.Cancel)

        assertThat(update.effect).isEqualTo(MfaEffect.Restart)
    }

    @Test
    fun `recovery code - Continue - tells the server once`() {
        val save = reducer.savingCode()

        val update = reducer.handleIntent(save, MfaIntent.ConfirmRecoveryCode)
        val again = reducer.handleIntent(update.state, MfaIntent.ConfirmRecoveryCode)

        assertThat(update.state).isEqualTo(save.copy(isConfirming = true))
        assertThat(update.commands).containsExactly(MfaCommand.ConfirmRecoveryCode)
        assertThat(again.commands).isEmpty()
    }

    @Test
    fun `recovery code - Continue got no answer or the server failed - keeps the code on show for another tap`() {
        val confirming = reducer.savingCode().copy(isConfirming = true)

        listOf(MfaError.Network(), MfaError.Unexpected()).forEach { error ->
            val update = reducer.handleOutcome(confirming, MfaOutcome.CodeFailed(error))

            assertThat(update.state).isEqualTo(confirming.copy(isConfirming = false, requestError = error))
            assertThat(update.effect).isNull()
            // The next tap tells the server again, with the same code, and clears the line.
            val again = reducer.handleIntent(update.state, MfaIntent.ConfirmRecoveryCode)
            assertThat(again.commands).containsExactly(MfaCommand.ConfirmRecoveryCode)
            assertThat((again.state as MfaState.SaveRecoveryCode).requestError).isNull()
        }
    }

    @Test
    fun `recovery code - Continue refused for any other reason - ends the set-up, as a session that has ended`() {
        val confirming = reducer.savingCode().copy(isConfirming = true)

        listOf(MfaError.TokenInvalid(), MfaError.TooManyAttempts()).forEach { error ->
            val update = reducer.handleOutcome(confirming, MfaOutcome.CodeFailed(error))

            assertThat(update.state).isEqualTo(MfaState.Failed(error))
            assertThat(update.effect).isEqualTo(MfaEffect.Failed(error))
        }
    }

    @Test
    fun `recovery code - a sign-in's own, Continue answered by a server that failed - still ends, as it did`() {
        val signIn = reducer.savingCode().copy(isSetUp = false, isConfirming = true)
        val error = MfaError.Unexpected()

        val update = reducer.handleOutcome(signIn, MfaOutcome.CodeFailed(error))

        assertThat(update.state).isEqualTo(MfaState.Failed(error))
        assertThat(update.effect).isEqualTo(MfaEffect.Failed(error))
    }

    @Test
    fun `recovery code - Continue answered when none is being confirmed - is dropped`() {
        val save = reducer.savingCode()

        assertThat(reducer.handleOutcome(save, MfaOutcome.CodeFailed(MfaError.Unexpected()))).isEqualTo(MfaUpdate(save))
    }

    // endregion

    // region secrets

    @Test
    fun `states, intents, commands and outcomes - never print the number`() {
        val printed = listOf(
            reducer.numberScreen(),
            reducer.submit(reducer.numberScreen()).state,
            reducer.submit(reducer.numberScreen()).commands.single(),
            MfaIntent.SubmitNumber(NUMBER, COUNTRY),
            reducer.codeScreen(),
            MfaFactor.EnrolledPhone(NUMBER, COUNTRY, MASKED),
        ).joinToString { it.toString() }

        assertThat(printed).doesNotContain("4155550123")
    }

    @Test
    fun `the new recovery code - is never printed`() {
        val printed = listOf(
            reducer.savingCode(),
            MfaOutcome.RecoveryCodeFetched(NEW_CODE),
            MfaCommand.StartRecoveryCode,
        ).joinToString { it.toString() }

        assertThat(printed).doesNotContain(NEW_CODE)
    }

    // endregion

    private fun MfaReducer.submit(state: MfaState): MfaUpdate =
        handleIntent(state, MfaIntent.SubmitNumber(NUMBER, COUNTRY))

    /** The number step, the user having chosen the phone on the list. */
    private fun MfaReducer.numberScreen(): MfaState {
        val list = start().state as MfaState.ChooseEnrollment
        return handleIntent(list, MfaIntent.SelectEnrollment(list.options.first())).state
    }

    /** The code step, the user having come through the list and the number. */
    private fun MfaReducer.codeScreen(resendAfter: Int = MfaReducer.RESEND_COOLDOWN_SECONDS): MfaState {
        val sending = submit(numberScreen()).state
        val code = handleOutcome(sending, MfaOutcome.EnrollSent(MASKED)).state as MfaState.CodeEntry
        return code.copy(resend = CodeResend(isOffered = true, secondsLeft = resendAfter))
    }

    /** The code step, the typed code on its way to be checked. */
    private fun MfaReducer.verifyingCode(): MfaState.CodeEntry =
        (codeScreen() as MfaState.CodeEntry).copy(phase = CodePhase.Verifying)

    /** The recovery code of a set-up, on show to be saved. */
    private fun MfaReducer.savingCode(): MfaState.SaveRecoveryCode =
        handleOutcome(verifyingCode(), MfaOutcome.RecoveryCodeFetched(NEW_CODE)).state as MfaState.SaveRecoveryCode

    /** The recovery code of a set-up, which the lost connection kept from coming. */
    private fun MfaReducer.missingCode(): MfaState.RecoveryCodeMissing =
        handleOutcome(verifyingCode(), MfaOutcome.RecoveryCodeFetchFailed(MfaError.Network()))
            .state as MfaState.RecoveryCodeMissing

    private companion object {
        const val NUMBER = "+14155550123"
        const val COUNTRY = "United States"
        const val MASKED = "+1415*****23"
        const val NEW_CODE = "ABCD-EFGH-IJKL"
        val SERVER_FAILED = MfaState.RecoveryCodeMissing.Cause.ServerFailed
    }
}
