package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.universalcomponents.feature.mfachallenge.AuthenticatorListHeader
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaFactorId
import com.auth0.universalcomponents.feature.mfachallenge.MfaScreens
import com.auth0.universalcomponents.feature.mfachallenge.MfaStep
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
    fun `the sheet - closing it - is the step's own switch to the list, and it is busy only while a request is on its way`() {
        val screens = MfaScreens()

        val sending = MfaState.EnrollNumber(phase = EnrollPhase.Sending).step().onSetUpList(screens)?.sheet
        val idle = number.step().onSetUpList(screens)?.sheet
        val verifying = code.copy(phase = CodePhase.Verifying).step().onSetUpList(screens)?.sheet
        val resending = code.copy(phase = CodePhase.Resending).step().onSetUpList(screens)?.sheet
        idle?.close?.invoke()
        code.step().onSetUpList(screens)?.sheet?.close?.invoke()

        assertThat(sending?.isBusy).isTrue()
        assertThat(idle?.isBusy).isFalse()
        assertThat(verifying?.isBusy).isTrue()
        assertThat(resending?.isBusy).isTrue()
        assertThat(intents).containsExactly(MfaIntent.CloseSheet, MfaIntent.CloseSheet)
    }

    private companion object {
        val PUSH_A = MfaFactor.Push(0, "Jane's phone")
        val PUSH_B = MfaFactor.Push(1, "Jane's tablet")
    }
}
