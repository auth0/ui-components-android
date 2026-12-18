package com.auth0.universalcomponents.feature.mfachallenge.presentation.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginFieldLabel
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInlineError
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInputField
import com.auth0.universalcomponents.feature.embedded.presentation.components.rememberDismissibleError
import com.auth0.universalcomponents.feature.embedded.presentation.screens.CountryChip
import com.auth0.universalcomponents.feature.embedded.presentation.screens.deviceCountry
import com.auth0.universalcomponents.feature.embedded.presentation.screens.maxNumberDigits
import com.auth0.universalcomponents.feature.embedded.presentation.screens.splitPhone
import com.auth0.universalcomponents.feature.mfachallenge.AuthenticatorListHeader
import com.auth0.universalcomponents.feature.mfachallenge.AuthenticatorListModel
import com.auth0.universalcomponents.feature.mfachallenge.MfaError
import com.auth0.universalcomponents.feature.mfachallenge.MfaFactorId
import com.auth0.universalcomponents.feature.mfachallenge.MfaScreens
import com.auth0.universalcomponents.feature.mfachallenge.MfaStep
import com.auth0.universalcomponents.feature.mfachallenge.PhoneChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.PhoneEnrollmentError
import com.auth0.universalcomponents.feature.mfachallenge.PhoneEnrollmentModel
import com.auth0.universalcomponents.feature.mfachallenge.RecoveryCodeChallengeModel
import com.auth0.universalcomponents.feature.mfachallenge.ResolvedMfaMessages
import com.auth0.universalcomponents.feature.mfachallenge.domain.model.EnrollmentOption
import com.auth0.universalcomponents.feature.mfachallenge.presentation.enrollmentListModel
import com.auth0.universalcomponents.presentation.ui.components.sheet.Auth0BottomSheet
import com.auth0.universalcomponents.presentation.ui.components.sheet.Auth0BottomSheetScope
import com.auth0.universalcomponents.presentation.ui.flow.FlowPrimaryButton
import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.auth0.universalcomponents.theme.Auth0Theme
import com.auth0.universalcomponents.utils.ValidationUtil
import com.auth0.universalcomponents.utils.toAsciiDigits

/*
 * The standard screens of setting a phone up. Like the challenge screens they draw a public model with the resolved
 * words, exactly what a screen the app replaced receives, and the frame is the host's. The number and the code are one
 * sheet over the list of things to set up, whose content changes in place.
 */

/** What the standard screens draw for a step of setting up: the [list], and over it the [sheet] when it is open. */
internal class SetUpOnList(val list: AuthenticatorListModel, val sheet: SetUpSheet?)

/** The step in the sheet: the number, the code that was texted to it, or the recovery code to save. */
internal sealed interface SetUpSheet {

    /** What the sheet's close button, a swipe down, a tap outside and Back do: back to the list. */
    val close: () -> Unit

    /** The sheet can't be closed: a request is on its way, or the step can't be left. */
    val isLocked: Boolean

    class Number(val model: PhoneEnrollmentModel) : SetUpSheet {
        override val close: () -> Unit get() = model.switchFactor
        override val isLocked: Boolean get() = model.isSending
    }

    class Code(val model: PhoneChallengeModel) : SetUpSheet {
        override val close: () -> Unit get() = model.switchFactor

        // While a code goes out again the sheet stays: closing it and setting up again could send a second text.
        override val isLocked: Boolean get() = model.isVerifying || model.isResending
    }

    /** The only copy of the code is on show, so nothing here leaves the step: the user saves it and continues. */
    class Recovery(val model: RecoveryCodeChallengeModel) : SetUpSheet {
        override val close: () -> Unit get() = {}
        override val isLocked: Boolean get() = true
    }
}

/**
 * The part of [this] the standard screens draw: the list of things to set up, with the sheet over it for the number and
 * the code. Null for a step that is not about setting up, and for one the app drew itself, which then draws all of it.
 */
internal fun MfaStep.onSetUpList(screens: MfaScreens): SetUpOnList? = when (this) {
    is MfaStep.AuthenticatorList ->
        if (model.header == AuthenticatorListHeader.Enroll) SetUpOnList(model, sheet = null) else null

    is MfaStep.PhoneEnrollment ->
        if (screens.phoneEnrollment == null) {
            SetUpOnList(listBehindSheet(model.cancel), SetUpSheet.Number(model))
        } else {
            null
        }

    is MfaStep.Factor -> {
        val model = step.model
        when {
            screens.factors[step.factor] != null -> null
            step.factor == MfaFactorId.PhoneEnrollment && model is PhoneChallengeModel ->
                SetUpOnList(listBehindSheet(model.cancel), SetUpSheet.Code(model))
            step.factor == MfaFactorId.RecoveryCodeEnrollment && model is RecoveryCodeChallengeModel ->
                SetUpOnList(listBehindSheet(model.cancel), SetUpSheet.Recovery(model))
            else -> null
        }
    }

    else -> null
}

/**
 * The list behind an open sheet: the same one, whose row does nothing under it. The phone is the only thing to set up
 * today, so it is the only row; a second option needs the list's own options passed here.
 */
private fun listBehindSheet(cancel: () -> Unit) =
    enrollmentListModel(listOf(EnrollmentOption.Phone), cancel, onIntent = {})

/**
 * What the sheet tells the engine: that one is on screen, so a sign-in waits for it, and that it has slid away. A screen
 * with no engine to tell uses [None].
 */
internal class SheetSignals(val onShown: (Boolean) -> Unit, val onClosed: () -> Unit) {
    companion object {
        val None = SheetSignals(onShown = {}, onClosed = {})
    }
}

/** The list of things to set up and, when [SetUpOnList.sheet] is there, the sheet of the step over it. */
@Composable
internal fun MfaSetUpOnList(
    setUp: SetUpOnList,
    screens: MfaScreens,
    messages: ResolvedMfaMessages,
    isLeaving: Boolean,
    signals: SheetSignals = SheetSignals.None,
) {
    val replacement = screens.authenticatorList
    if (replacement != null) replacement(setUp.list, messages) else MfaAuthenticatorListScreen(setUp.list, messages)
    setUp.sheet?.let { MfaSetUpSheet(it, messages, isLeaving, signals) }
}

/**
 * The number, then the code, then the recovery code, in the same sheet. The close button, a swipe down, a tap outside and
 * Back go back to the list, and wait while a request is on its way. The recovery code can't be left: the sheet has no close
 * button, is locked and hides from screenshots. The sheet closes with its animation once the step is [isLeaving].
 */
@Composable
private fun MfaSetUpSheet(
    sheet: SetUpSheet,
    messages: ResolvedMfaMessages,
    isLeaving: Boolean,
    signals: SheetSignals,
) {
    var isPickingCountry by rememberSaveable { mutableStateOf(false) }
    val showsCountries = isPickingCountry && sheet is SetUpSheet.Number
    val isRecovery = sheet is SetUpSheet.Recovery
    val closeButton: @Composable Auth0BottomSheetScope.() -> Unit = {
        // Over the list of countries the button goes back to the number, which the lock does not stop.
        CloseButton(
            contentDescription = if (showsCountries) {
                stringResource(R.string.embedded_login_back)
            } else {
                messages.errors.close
            },
            onClick = if (showsCountries) ({ isPickingCountry = false }) else null,
        )
    }
    Auth0BottomSheet(
        onDismissRequest = sheet.close,
        isDismissLocked = sheet.isLocked || showsCountries,
        isSecure = isRecovery,
        // The list of countries scrolls by itself.
        scrollable = !showsCountries,
        header = if (isRecovery) null else closeButton,
    ) {
        DisposableEffect(Unit) {
            signals.onShown(true)
            onDispose { signals.onShown(false) }
        }
        LaunchedEffect(isLeaving) { if (isLeaving) dismiss(then = signals.onClosed) }
        // The sheet is locked over the list of countries, which would leave Back doing nothing: it goes back to the number.
        BackHandler(enabled = showsCountries) { isPickingCountry = false }
        // A step's size change is animated, so the sheet grows and shrinks with it instead of jumping.
        Column(
            modifier = Modifier.animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingLg),
        ) {
            when (sheet) {
                is SetUpSheet.Number -> NumberContent(sheet.model, messages.phoneEnrollment, showsCountries) {
                    isPickingCountry = it
                }

                is SetUpSheet.Code -> CodeContent(sheet.model, messages.phoneEnrollment)

                is SetUpSheet.Recovery -> RecoveryContent(sheet.model, messages.recoveryCodeChallenge)
            }
        }
    }
}

/**
 * Dial codes (digits only) of the countries whose numbers really start with 0: Italy and San Marino, and the plans of
 * Côte d'Ivoire, Benin and Gabon. Anywhere else a leading 0 is the trunk prefix, which is not dialled from abroad.
 */
private val DIAL_CODES_KEEPING_ZERO = setOf("39", "378", "225", "229", "241")

/**
 * [national] as it is dialled from abroad from this country: `07700900123` is `+44 7700900123`. Null for a number that
 * starts `00`, which is an international prefix and not a number.
 */
internal fun Country.dialledFrom(national: String): String? {
    if (!national.startsWith("0") || phoneCode.removePrefix("+") in DIAL_CODES_KEEPING_ZERO) return national
    return national.drop(1).takeUnless { it.startsWith("0") }
}

/** The number, in the field and the country picker the first factor uses. It is checked on the device before it is sent. */
@Composable
private fun Auth0BottomSheetScope.NumberContent(
    model: PhoneEnrollmentModel,
    words: ResolvedMfaMessages.PhoneEnrollment,
    isPickingCountry: Boolean,
    setPickingCountry: (Boolean) -> Unit,
) {
    val dimensions = Auth0Theme.dimensions
    val (initialCountry, initialNumber) = remember {
        val country = model.country?.let { name -> Country.countries.firstOrNull { it.name == name } }
        if (country != null) {
            country to model.number.removePrefix(country.phoneCode)
        } else {
            splitPhone(model.number, deviceCountry())
        }
    }
    var countryIndex by rememberSaveable { mutableIntStateOf(Country.countries.indexOf(initialCountry)) }
    var number by rememberSaveable { mutableStateOf(initialNumber) }
    var isInvalidPhone by rememberSaveable { mutableStateOf(false) }
    val selected = Country.countries[countryIndex]
    val serverError = rememberDismissibleError(lineFor(model, words))
    val activeError = if (isInvalidPhone) words.number.invalid else serverError.message
    val submit = {
        if (!model.isSending) {
            val dialled = selected.dialledFrom(number)
            if (dialled != null && ValidationUtil.isValidPhoneNumber(dialled)) {
                model.submit(selected.phoneCode + dialled, selected.name)
            } else {
                isInvalidPhone = true
            }
        }
    }
    if (isPickingCountry) {
        CountryStep { country ->
            countryIndex = Country.countries.indexOf(country)
            number = number.take(country.maxNumberDigits())
            setPickingCountry(false)
        }
        return
    }
    StepSlotsLayout(
        sheet = this,
        modifier = Modifier,
        pageDescription = { Header(title = words.number.title, subtitle = words.number.description) },
        content = {
            Column {
                LoginFieldLabel(words.number.label, gap = dimensions.spacingSm)
                LoginInputField(
                    value = number,
                    onValueChange = {
                        number = it.toAsciiDigits().take(selected.maxNumberDigits())
                        isInvalidPhone = false
                        serverError.dismiss()
                    },
                    isInvalid = activeError != null,
                    enabled = !model.isSending,
                    keyboardType = KeyboardType.Phone,
                    placeholder = stringResource(R.string.phone_number_placeholder),
                    leading = {
                        CountryChip(selected, enabled = !model.isSending, onClick = { setPickingCountry(true) })
                    },
                    onDone = submit,
                    requestFocusOnAppear = false,
                )
                activeError?.let { LoginInlineError(it) }
            }
        },
        primaryAction = {
            FlowPrimaryButton(
                title = words.number.continueButton,
                onClick = submit,
                isLoading = model.isSending,
                enabled = number.isNotBlank() && !model.isSending,
            )
        },
        secondaryAction = null,
    )
}

/** The code, on the code screen's body the challenge uses, with Edit after the number it went to. */
@Composable
private fun Auth0BottomSheetScope.CodeContent(
    model: PhoneChallengeModel,
    words: ResolvedMfaMessages.PhoneEnrollment,
) {
    MfaCodeEntry(
        // The sheet's close button goes back to the list, so no "Verify another way" link is drawn as well.
        model = model.copy(canSwitch = false),
        words = CodeEntryWords(
            title = words.code.title,
            subtitle = words.code.description(model.phoneNumber),
            codeLabel = words.code.codeLabel,
            verifyButton = words.code.verifyButton,
            wrongCode = words.code.wrongCode,
            noConnection = words.noConnection,
            verifyAnotherWay = "",
            sent = SentCodeWords(
                expiredCode = words.code.expiredCode,
                tooManyRequests = words.code.tooManyRequests,
                resendButton = words.code.resend.button,
                resendCooldown = words.code.resend.cooldown,
            ),
            editLabel = words.edit,
        ),
        sheet = this,
        onEdit = model.edit,
        requestFocusOnAppear = false,
    )
}

/**
 * The recovery code to save, in the body the challenge uses to save a new one; or, when the connection dropped before it
 * came, the line that says so with "Try again". With no close button above it, it sits a little below the grabber.
 */
@Composable
private fun Auth0BottomSheetScope.RecoveryContent(
    model: RecoveryCodeChallengeModel,
    words: ResolvedMfaMessages.RecoveryCodeChallenge,
) {
    val newCode = model.newCode
    Box(modifier = Modifier.padding(top = Auth0Theme.dimensions.spacingXs)) {
        if (newCode == null) {
            MfaRecoveryCodeMissing(
                isRetrying = model.isVerifying,
                requestError = model.requestError,
                onRetry = model.retry,
                words = words,
                sheet = this@RecoveryContent,
            )
        } else {
            MfaRecoveryCodeSave(
                newCode = newCode,
                isConfirming = model.isVerifying,
                requestError = model.requestError,
                onConfirm = model.confirm,
                words = words,
                sheet = this@RecoveryContent,
            )
        }
    }
}

/** The line under the number: what the server refused, or that a send got no answer. */
private fun lineFor(model: PhoneEnrollmentModel, words: ResolvedMfaMessages.PhoneEnrollment): String? = when {
    model.error == PhoneEnrollmentError.InvalidNumber -> words.number.invalid
    model.error == PhoneEnrollmentError.TooManyRequests -> words.number.tooManyRequests
    model.requestError is MfaError.Network -> words.noConnection
    else -> null
}
