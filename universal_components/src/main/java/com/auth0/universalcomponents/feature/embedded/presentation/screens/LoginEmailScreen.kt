package com.auth0.universalcomponents.feature.embedded.presentation.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.domain.model.LoginOption
import com.auth0.universalcomponents.feature.embedded.presentation.components.AlternativesState
import com.auth0.universalcomponents.feature.embedded.presentation.components.EntryRole
import com.auth0.universalcomponents.feature.embedded.presentation.components.EntryStepLayout
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginAlternativeMethods
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginFieldLabel
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInlineError
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInputField
import com.auth0.universalcomponents.feature.embedded.presentation.components.isShownWith
import com.auth0.universalcomponents.feature.embedded.presentation.components.rememberDismissibleError
import com.auth0.universalcomponents.presentation.ui.flow.FlowPrimaryButton

/** Lenient on purpose; the server has the final say. */
internal val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

/**
 * Collects the email the code or password is for. [onContinue] receives the trimmed email once it looks valid.
 * [errorMessage] comes from the server, hides once the user edits the field, and comes back when the server reports
 * again. Any [otherMethods] add the "OR" divider and one "Continue with …" button each below Continue, as designed; they
 * are off while [isLoading]. On the first screen ([isEntry]) it is the entry screen, with the logo and a centered title, and [role]
 * sets that title and the link to sign-up or log in.
 */
@Composable
internal fun LoginEmailScreen(
    onContinue: (String) -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.embedded_login_email_title),
    email: String = "",
    isLoading: Boolean = false,
    errorMessage: String? = null,
    otherMethods: List<LoginOption> = emptyList(),
    onChooseMethod: (LoginOption) -> Unit = {},
    alternativesState: AlternativesState = AlternativesState.None,
    isEntry: Boolean = false,
    role: EntryRole = EntryRole.Login(),
) {
    val isBusy = isLoading || alternativesState.isBusy
    var value by rememberSaveable { mutableStateOf(email) }
    var isInvalidEmail by rememberSaveable { mutableStateOf(false) }
    val serverError = rememberDismissibleError(errorMessage)

    val activeError = if (isInvalidEmail) {
        stringResource(R.string.embedded_login_error_invalid_email)
    } else {
        serverError.message
    }
    val submit = {
        val trimmed = value.trim()
        // A second tap while the request is on its way is dropped.
        if (!isBusy) {
            if (EMAIL_PATTERN.matches(trimmed)) onContinue(trimmed) else isInvalidEmail = true
        }
    }

    EntryStepLayout(
        isEntry = isEntry,
        role = role,
        isEnabled = !isBusy,
        title = title,
        modifier = modifier,
        field = {
            LoginFieldLabel(stringResource(R.string.embedded_login_email_label))
            LoginInputField(
                value = value,
                onValueChange = {
                    value = it
                    isInvalidEmail = false
                    serverError.dismiss()
                },
                isInvalid = activeError != null,
                enabled = !isBusy,
                onDone = submit,
                // The first screen leaves the keyboard closed until the user taps the field.
                requestFocusOnAppear = !isEntry,
            )
            activeError?.let { LoginInlineError(it) }
        },
        continueButton = {
            FlowPrimaryButton(
                title = stringResource(R.string.embedded_login_continue),
                onClick = submit,
                isLoading = isLoading,
                enabled = value.isNotBlank() && !isBusy,
            )
        },
        alternatives = if (alternativesState.isShownWith(otherMethods)) {
            {
                LoginAlternativeMethods(otherMethods, onChooseMethod, enabled = !isBusy, state = alternativesState)
            }
        } else {
            null
        },
    )
}
