package com.auth0.universalcomponents.feature.mfachallenge.presentation

import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.MfaFactor
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Which way MFA's steps slide: a set-up is one screen with a sheet changing over it, so nothing slides inside it. */
class MfaHostNavigationTest {

    private val phone = MfaFactor.EnrolledPhone("+14155550123", "UnitedStates", "+1415*****23")

    private val setUp = listOf(
        MfaState.ChooseEnrollment(listOf(EnrollmentOption.Phone)),
        MfaState.EnrollNumber(),
        codeOf(phone, resend = CodeResend(isOffered = true, secondsLeft = 60)),
    )

    @Test
    fun `set-up - the list, the number and the code - are one screen, so nothing animates between them`() {
        assertThat(setUp.map { it.transitionIdentity }.toSet()).hasSize(1)
    }

    @Test
    fun `set-up - the list, the number and the code - are at one depth, so going back is never a push`() {
        assertThat(setUp.map { it.navigationDepth }.toSet()).hasSize(1)
    }

    @Test
    fun `set-up - the code of a challenge - is a screen of its own`() {
        val challenge = codeOf(MfaFactor.RecoveryCode, resend = null)

        assertThat(challenge.transitionIdentity).isNotEqualTo(setUp.first().transitionIdentity)
    }

    private fun codeOf(factor: MfaFactor.Code, resend: CodeResend?) = MfaState.CodeEntry(
        round = MfaRound(number = 1, factors = listOf(factor)),
        factor = factor,
        phase = CodePhase.Ready,
        resend = resend,
    )
}
