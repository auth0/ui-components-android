package com.auth0.universalcomponents.feature.embedded.signup.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.LocalEmbeddedEntry
import com.auth0.universalcomponents.feature.embedded.presentation.components.DismissibleError
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginFieldLabel
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInlineError
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInputField
import com.auth0.universalcomponents.feature.embedded.presentation.components.rememberDismissibleError
import com.auth0.universalcomponents.feature.embedded.presentation.components.resolved
import com.auth0.universalcomponents.feature.embedded.presentation.screens.CountryChip
import com.auth0.universalcomponents.feature.embedded.presentation.screens.deviceCountry
import com.auth0.universalcomponents.feature.embedded.presentation.screens.maxNumberDigits
import com.auth0.universalcomponents.feature.embedded.presentation.screens.splitPhone
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupKind
import com.auth0.universalcomponents.presentation.ui.flow.FlowPrimaryButton
import com.auth0.universalcomponents.presentation.ui.flow.FlowScreenHeader
import com.auth0.universalcomponents.presentation.ui.flow.FlowStepLayout
import com.auth0.universalcomponents.presentation.ui.flow.flowSurface
import com.auth0.universalcomponents.presentation.ui.mfa.phone.Country
import com.auth0.universalcomponents.presentation.ui.mfa.phone.CountrySelectorSheet
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * The first screen of a sign-up that asks for more than one identifier: a field for each, email above phone, and
 * Continue under them. A verified identifier is shown read-only. Continue is on once every required field is good and
 * every optional one is empty or good; a field holding something wrong says so when the user leaves it, and Return from
 * the last field does the same when Continue is off. While [isSubmitting] the fields ignore input and the keyboard
 * closes; when the request ends the focus goes back to where the user has work. [returnedFrom] is the kind whose screen
 * the user came back from with Edit or Back, so its field is the one to change. [onContinue] gets what is typed, in the
 * form's order, an empty optional field left out. [error] is the server's word on one field.
 */
@Composable
internal fun SignupFormScreen(
    draft: SignupDraft,
    isSubmitting: Boolean,
    error: SignupFieldError?,
    returnedFrom: SignupKind?,
    typedCountry: Country?,
    onCountryTyped: (Country) -> Unit,
    onContinue: (List<SignupIdentifier>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = draft.formRows()
    val phone = draft.valueOf(SignupKind.Phone)
    // Only the first draw is seeded from the draft. The form is one screen whatever the draft holds (see
    // transitionIdentity), and a new draft holds what the user just typed, so the fields already show it.
    val (initialCountry, initialNumber) = remember {
        typedCountry.keptFor(phone)?.let { it to phone.removePrefix(it.phoneCode) } ?: splitPhone(phone, deviceCountry())
    }
    var email by rememberSaveable { mutableStateOf(draft.valueOf(SignupKind.Email)) }
    var countryIndex by rememberSaveable {
        mutableIntStateOf(Country.countries.indexOf(initialCountry).coerceAtLeast(0))
    }
    var number by rememberSaveable { mutableStateOf(initialNumber) }
    var isPickingCountry by rememberSaveable { mutableStateOf(false) }
    var isEmailFlagged by rememberSaveable { mutableStateOf(false) }
    var isPhoneFlagged by rememberSaveable { mutableStateOf(false) }
    val country = Country.countries[countryIndex]
    val texts = mapOf(SignupKind.Email to email, SignupKind.Phone to number)
    val canContinue = rows.firstToFix(texts) == null

    val focusRequesters = remember { SignupKind.entries.associateWith { FocusRequester() } }
    val focusOn: (SignupKind) -> Unit = { focusRequesters.getValue(it).requestFocus() }
    // Where the user has work: the field with a server error, the one they came back to change, or the one to fill or
    // fix. Again when a request ends.
    LaunchedEffect(isSubmitting, error) {
        if (!isSubmitting) rows.focusTarget(texts, error?.kind, returnedFrom)?.let { focusOn(it.kind) }
    }

    val flagInvalid: (SignupKind) -> Unit = { kind ->
        when (kind) {
            SignupKind.Email -> isEmailFlagged = kind.entryOf(email) == FieldEntry.Invalid
            SignupKind.Phone -> isPhoneFlagged = kind.entryOf(number) == FieldEntry.Invalid
        }
    }
    val focusManager = LocalFocusManager.current
    val submit = {
        // Return on the keyboard bypasses the button's guard.
        if (!isSubmitting) {
            val toFix = rows.firstToFix(texts)
            if (toFix == null) {
                // The keyboard closes only when the form goes on; a field to fix keeps it, with the focus moved there.
                focusManager.clearFocus()
                val typed = rows.filterNot { it.isLocked }.mapNotNull { row ->
                    when (row.kind) {
                        SignupKind.Email -> identifierOf(SignupKind.Email, email)
                        SignupKind.Phone -> identifierOf(SignupKind.Phone, number, country.phoneCode)
                    }
                }
                if (typed.any { it.kind == SignupKind.Phone }) onCountryTyped(country)
                onContinue(typed)
            } else {
                rows.forEach { flagInvalid(it.kind) }
                focusOn(toFix.kind)
            }
        }
    }

    val emailError = rememberDismissibleError(error.messageFor(SignupKind.Email))
    val phoneError = rememberDismissibleError(error.messageFor(SignupKind.Phone))
    val continueHint = stringResource(R.string.embedded_signup_form_fill_required)

    FlowStepLayout(
        modifier = modifier,
        pageDescription = { FlowScreenHeader(title = LocalEmbeddedEntry.current.messages.resolved().signUpTitle) },
        content = {
            // Wider than the label-to-field gap, so each label reads with its own field.
            Column(verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingXl)) {
                rows.forEach { row ->
                    val next = rows.nextEditableAfter(row.kind)
                    val keys = FieldKeys(
                        focusRequester = focusRequesters.getValue(row.kind),
                        imeAction = if (next != null) ImeAction.Next else ImeAction.Done,
                        onNext = { next?.let { focusOn(it.kind) } },
                        onDone = submit,
                        // The country sheet takes the focus off the number, which isn't finished yet.
                        onBlur = { if (!isSubmitting && !isPickingCountry) flagInvalid(row.kind) },
                    )
                    when (row.kind) {
                        SignupKind.Email -> if (row.isLocked) {
                            VerifiedField(row, value = email)
                        } else {
                            EmailField(
                                row = row,
                                value = email,
                                onValueChange = {
                                    if (!isSubmitting) {
                                        email = it
                                        isEmailFlagged = false
                                        emailError.dismiss()
                                    }
                                },
                                isFlagged = isEmailFlagged,
                                serverError = emailError,
                                keys = keys,
                            )
                        }

                        SignupKind.Phone -> if (row.isLocked) {
                            VerifiedField(row, value = number, country = country)
                        } else {
                            PhoneField(
                                row = row,
                                number = number,
                                onNumberChange = {
                                    if (!isSubmitting) {
                                        number = it.filter(Char::isDigit).take(country.maxNumberDigits())
                                        isPhoneFlagged = false
                                        phoneError.dismiss()
                                    }
                                },
                                country = country,
                                canPickCountry = !isSubmitting,
                                onPickCountry = { isPickingCountry = true },
                                isFlagged = isPhoneFlagged,
                                serverError = phoneError,
                                keys = keys,
                            )
                        }
                    }
                }
            }
        },
        primaryAction = {
            FlowPrimaryButton(
                title = stringResource(R.string.embedded_login_continue),
                onClick = submit,
                modifier = Modifier.semantics { if (!canContinue) stateDescription = continueHint },
                isLoading = isSubmitting,
                enabled = canContinue && !isSubmitting,
            )
        },
        pinActionsToBottom = false,
    )

    if (isPickingCountry) {
        CountrySelectorSheet(
            countries = Country.countries,
            onCountrySelected = {
                countryIndex = Country.countries.indexOf(it)
                number = number.take(it.maxNumberDigits())
                // A new country can make a rejected number right.
                isPhoneFlagged = false
                phoneError.dismiss()
                isPickingCountry = false
            },
            onDismiss = { isPickingCountry = false },
        )
    }
}

/** The server's words on [kind]'s field, when the error is about it. */
@Composable
private fun SignupFieldError?.messageFor(kind: SignupKind): String? =
    this?.takeIf { it.kind == kind }?.error?.text(kind)

/** What [text] makes of [kind], with [prefix] before it (a phone's dial code), when it is good. */
private fun identifierOf(kind: SignupKind, text: String, prefix: String = ""): SignupIdentifier? =
    if (kind.entryOf(text) == FieldEntry.Valid) SignupIdentifier(kind, prefix + text.trim()) else null

/** What a field's keyboard and focus do: where the focus is kept, its action key, Next, Done, and leaving the field. */
private class FieldKeys(
    val focusRequester: FocusRequester,
    val imeAction: ImeAction,
    val onNext: () -> Unit,
    val onDone: () -> Unit,
    val onBlur: () -> Unit,
)

/** Calls [onBlur] when the user leaves the field after having been in it. */
@Composable
private fun Modifier.onBlur(onBlur: () -> Unit): Modifier {
    var hadFocus by remember { mutableStateOf(false) }
    val currentOnBlur by rememberUpdatedState(onBlur)
    return onFocusChanged {
        if (hadFocus && !it.isFocused) currentOnBlur()
        hadFocus = it.isFocused
    }
}

@Composable
private fun EmailField(
    row: SignupFormRow,
    value: String,
    onValueChange: (String) -> Unit,
    isFlagged: Boolean,
    serverError: DismissibleError,
    keys: FieldKeys,
) {
    Column {
        FieldLabel(row)
        LoginInputField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.onBlur(keys.onBlur),
            isInvalid = isFlagged || serverError.message != null,
            focusRequester = keys.focusRequester,
            requestFocusOnAppear = false,
            imeAction = keys.imeAction,
            onNext = keys.onNext,
            onDone = keys.onDone,
            clearFocusOnDone = false,
        )
        val shown = if (isFlagged) stringResource(R.string.embedded_login_error_invalid_email) else serverError.message
        shown?.let { LoginInlineError(it) }
    }
}

@Composable
private fun PhoneField(
    row: SignupFormRow,
    number: String,
    onNumberChange: (String) -> Unit,
    country: Country,
    canPickCountry: Boolean,
    onPickCountry: () -> Unit,
    isFlagged: Boolean,
    serverError: DismissibleError,
    keys: FieldKeys,
) {
    Column {
        FieldLabel(row)
        LoginInputField(
            value = number,
            onValueChange = onNumberChange,
            modifier = Modifier.onBlur(keys.onBlur),
            isInvalid = isFlagged || serverError.message != null,
            keyboardType = KeyboardType.Phone,
            placeholder = stringResource(R.string.phone_number_placeholder),
            leading = { CountryChip(country, enabled = canPickCountry, onClick = onPickCountry) },
            focusRequester = keys.focusRequester,
            requestFocusOnAppear = false,
            imeAction = keys.imeAction,
            onNext = keys.onNext,
            onDone = keys.onDone,
            clearFocusOnDone = false,
        )
        val shown = if (isFlagged) stringResource(R.string.embedded_login_error_invalid_phone) else serverError.message
        shown?.let { LoginInlineError(it) }
    }
}

/** The label over a field: its name and "*" or "(Optional)", which a screen reader says as "required" or "optional". */
@Composable
private fun FieldLabel(row: SignupFormRow) {
    val name = stringResource(row.kind.fieldName)
    LoginFieldLabel(
        text = stringResource(
            if (row.isRequired) R.string.embedded_signup_field_required else R.string.embedded_signup_field_optional,
            name,
        ),
        description = stringResource(
            if (row.isRequired) {
                R.string.embedded_signup_field_required_description
            } else {
                R.string.embedded_signup_field_optional_description
            },
            name,
        ),
    )
}

/**
 * An identifier already verified: its label, and its value in a field that can't be edited. A phone number shows its
 * [country]'s flag and dial code, and can't change it. Only a screen reader is told it is verified, as one row.
 */
@Composable
private fun VerifiedField(row: SignupFormRow, value: String, country: Country? = null) {
    val name = stringResource(row.kind.fieldName)
    val spoken = country?.let { "${it.phoneCode} $value" } ?: value
    val description = stringResource(R.string.embedded_signup_field_verified_description, name, spoken)
    Column(modifier = Modifier.clearAndSetSemantics { contentDescription = description }) {
        FieldLabel(row)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = Auth0Theme.sizes.codeContainerHeight)
                .flowSurface(Auth0Theme.shapes.medium, isFocused = false, isError = false)
                .padding(horizontal = Auth0Theme.sizes.padding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (country != null) CountryChip(country, enabled = false, onClick = null)
            Text(
                text = value,
                style = Auth0Theme.typography.body,
                color = Auth0Theme.colors.textDefault,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The name of the field a kind is typed in. */
private val SignupKind.fieldName: Int
    get() = when (this) {
        SignupKind.Email -> R.string.embedded_login_email_label
        SignupKind.Phone -> R.string.phone_number_label
    }
