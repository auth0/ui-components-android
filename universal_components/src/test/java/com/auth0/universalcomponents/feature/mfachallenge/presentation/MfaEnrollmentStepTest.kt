package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.universalcomponents.feature.mfachallenge.AuthenticatorListHeader
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaFactorId
import com.auth0.universalcomponents.feature.mfachallenge.MfaScreens
import com.auth0.universalcomponents.feature.mfachallenge.MfaStep
import com.auth0.universalcomponents.feature.mfachallenge.RecoveryCodeChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.auth0.universalcomponents.feature.mfachallenge.presentation.screens.SetUpSheet
import com.auth0.universalcomponents.feature.mfachallenge.presentation.screens.onSetUpList
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** What the standard screens draw for a step of setting a phone up, and when they leave it to the app's own screens. */
class MfaEnrollmentStepTest {

    private val intents = mutableListOf<MfaIntent>()

    private fun MfaState.step() = toMfaStep(onIntent = { intents += it }, onLeave = {})

    private val phone = MfaFactor.EnrolledPhone("+14155550123", "United States", "+1415*****23")
    private val list = MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone))
    private val number = MfaState.EnrollNumber()
    private val code = MfaState.CodeEntry(MfaRound(1, listOf(phone)), phone, CodePhase.Ready, CodeResend(true, 30))
    private val save = MfaState.SaveRecoveryCode(code.round, NEW_CODE, isSetUp = true)
    private val missing = MfaState.RecoveryCodeMissing(code.round)

    @Test
    fun `standard screens - the list, the number and the code - are one list, with the sheet over it from the number on`() {
        val screens = MfaScreens()

        val onList = list.step().onSetUpList(screens)
        val onNumber = number.step().onSetUpList(screens)
        val onCode = code.step().onSetUpList(screens)

        assertThat(onList?.sheet).isNull()
        assertThat(onNumber?.sheet).isInstanceOf(SetUpSheet.Number::class.java)
        assertThat(onCode?.sheet).isInstanceOf(SetUpSheet.Code::class.java)
        // The list behind the sheet is the one it was opened from.
        assertThat(onList?.list?.header).isEqualTo(AuthenticatorListHeader.Enroll)
        assertThat(onNumber?.list?.header).isEqualTo(AuthenticatorListHeader.Enroll)
        assertThat(onCode?.list?.rows?.map { it.factor }).containsExactly(MfaFactorId.PhoneEnrollment)
    }

    @Test
    fun `standard screens - a step the app drew itself - is left to it, and the other step stays standard`() {
        val number = number.step()
        val code = code.step()

        val numberDrawn = MfaScreens { phoneEnrollment { _, _ -> } }
        val codeDrawn = MfaScreens { phoneEnrollmentCode { _, _ -> } }

        assertThat(number.onSetUpList(numberDrawn)).isNull()
        assertThat(code.onSetUpList(numberDrawn)?.sheet).isInstanceOf(SetUpSheet.Code::class.java)
        assertThat(code.onSetUpList(codeDrawn)).isNull()
        assertThat(number.onSetUpList(codeDrawn)?.sheet).isInstanceOf(SetUpSheet.Number::class.java)
    }

    @Test
    fun `standard screens - the list the app drew - is still the one behind the sheet`() {
        val screens = MfaScreens { authenticatorList { _, _ -> } }

        assertThat(list.step().onSetUpList(screens)).isNotNull()
        assertThat(number.step().onSetUpList(screens)?.list?.header).isEqualTo(AuthenticatorListHeader.Enroll)
    }

    @Test
    fun `standard screens - a challenge, and an ending - are not a set-up`() {
        val challenge = MfaState.ChooseFactor(MfaRound(1, listOf(PUSH_A, PUSH_B))).step()
        val ending = MfaState.Failed(MfaError.Network()).step()

        assertThat(challenge).isInstanceOf(MfaStep.AuthenticatorList::class.java)
        assertThat(challenge.onSetUpList(MfaScreens())).isNull()
        assertThat(ending.onSetUpList(MfaScreens())).isNull()
    }

    @Test
    fun `the sheet - closing it - is the step's own switch to the list, and it is locked while a number is sent or a code is checked or sent again`() {
        val screens = MfaScreens()

        val sending = MfaState.EnrollNumber(phase = EnrollPhase.Sending).step().onSetUpList(screens)?.sheet
        val idle = number.step().onSetUpList(screens)?.sheet
        val verifying = code.copy(phase = CodePhase.Verifying).step().onSetUpList(screens)?.sheet
        val resending = code.copy(phase = CodePhase.Resending).step().onSetUpList(screens)?.sheet
        idle?.close?.invoke()
        code.step().onSetUpList(screens)?.sheet?.close?.invoke()

        assertThat(sending?.isLocked).isTrue()
        assertThat(idle?.isLocked).isFalse()
        assertThat(verifying?.isLocked).isTrue()
        // Closing while a code goes out again could lead to a second text, so the sheet stays until it is out.
        assertThat(resending?.isLocked).isTrue()
        assertThat(intents).containsExactly(MfaIntent.CloseSheet, MfaIntent.CloseSheet)
    }

    @Test
    fun `the recovery code of a set-up - is a factor of its own, with its code to save and the sheet locked`() {
        val step = save.step()

        val factor = (step as MfaStep.Factor).step
        val model = factor.model as RecoveryCodeChallengeModel
        val onSheet = step.onSetUpList(MfaScreens())

        assertThat(factor.factor).isEqualTo(MfaFactorId.RecoveryCodeEnrollment)
        assertThat(model.newCode).isEqualTo(NEW_CODE)
        assertThat(onSheet?.sheet).isInstanceOf(SetUpSheet.Recovery::class.java)
        assertThat(onSheet?.sheet?.isLocked).isTrue()
        assertThat(onSheet?.list?.header).isEqualTo(AuthenticatorListHeader.Enroll)
        onSheet?.sheet?.close?.invoke()
        assertThat(intents).isEmpty()
    }

    @Test
    fun `the recovery code of a set-up - not come, the connection lost - is the same factor with no code, the line and Try again`() {
        val step = missing.step()

        val factor = (step as MfaStep.Factor).step
        val model = factor.model as RecoveryCodeChallengeModel
        val onSheet = step.onSetUpList(MfaScreens())
        model.retry()
        onSheet?.sheet?.close?.invoke()

        assertThat(factor.factor).isEqualTo(MfaFactorId.RecoveryCodeEnrollment)
        assertThat(model.newCode).isNull()
        assertThat(model.requestError).isInstanceOf(MfaError.Network::class.java)
        assertThat(model.isVerifying).isFalse()
        assertThat(onSheet?.sheet).isInstanceOf(SetUpSheet.Recovery::class.java)
        assertThat(onSheet?.sheet?.isLocked).isTrue()
        // Try again asks again; closing the sheet does nothing.
        assertThat(intents).containsExactly(MfaIntent.RetryRecoveryCode)
    }

    @Test
    fun `the recovery code of a set-up - Try again on its way - drops the line and shows progress on the button`() {
        val model = (missing.copy(isRetrying = true).step() as MfaStep.Factor).step.model as RecoveryCodeChallengeModel

        assertThat(model.requestError).isNull()
        assertThat(model.isVerifying).isTrue()
        assertThat(model.newCode).isNull()
    }

    @Test
    fun `the recovery code of a set-up - not come because the server failed - says so in the model, not that the connection dropped`() {
        val failed = missing.copy(cause = MfaState.RecoveryCodeMissing.Cause.ServerFailed)

        val model = (failed.step() as MfaStep.Factor).step.model as RecoveryCodeChallengeModel
        val noConnection = (missing.step() as MfaStep.Factor).step.model as RecoveryCodeChallengeModel

        assertThat(model.requestError).isInstanceOf(MfaError.Unexpected::class.java)
        assertThat(noConnection.requestError).isInstanceOf(MfaError.Network::class.java)
        assertThat(model.newCode).isNull()
    }

    @Test
    fun `the recovery code of a set-up - Continue answered by a server that failed - keeps the code, with that error in the model`() {
        val error = MfaError.Unexpected()

        val model = (save.copy(requestError = error).step() as MfaStep.Factor).step.model as RecoveryCodeChallengeModel

        assertThat(model.newCode).isEqualTo(NEW_CODE)
        assertThat(model.requestError).isSameInstanceAs(error)
        assertThat(model.isVerifying).isFalse()
    }

    @Test
    fun `the recovery code of a set-up - drawn by the app - is left to it, and a sign-in's own recovery code is not a set-up`() {
        val drawn = MfaScreens { recoveryCodeEnrollment { _, _ -> } }
        val challenge = MfaState.SaveRecoveryCode(MfaRound(2, listOf(PUSH_A)), NEW_CODE).step()

        assertThat(save.step().onSetUpList(drawn)).isNull()
        assertThat((challenge as MfaStep.Factor).step.factor).isEqualTo(MfaFactorId.RecoveryCode)
        assertThat(challenge.onSetUpList(MfaScreens())).isNull()
    }

    @Test
    fun `the recovery code of a set-up - Continue - tells the server, and nothing prints the code`() {
        val model = (save.step() as MfaStep.Factor).step.model as RecoveryCodeChallengeModel

        model.confirm()

        assertThat(intents).containsExactly(MfaIntent.ConfirmRecoveryCode)
        assertThat(model.toString()).doesNotContain(NEW_CODE)
        assertThat(save.toString()).doesNotContain(NEW_CODE)
    }

    private companion object {
        val PUSH_A = MfaFactor.Push(0, "Jane's phone")
        val PUSH_B = MfaFactor.Push(1, "Jane's tablet")
        const val NEW_CODE = "ABCD-EFGH-IJKL"
    }
}
