package com.auth0.universalcomponents.feature.embedded.presentation.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginAlternativeButton
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginFieldLabel
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginIdentifierRow
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInlineError
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginMethodDivider
import com.auth0.universalcomponents.feature.embedded.presentation.components.PasswordField
import com.auth0.universalcomponents.feature.embedded.presentation.components.rememberDismissibleError
import com.auth0.universalcomponents.presentation.ui.flow.FlowPrimaryButton
import com.auth0.universalcomponents.presentation.ui.flow.FlowScreenHeader
import com.auth0.universalcomponents.presentation.ui.flow.FlowStepLayout
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * Collects the password of whoever was entered on the screen before: [identifier], shown in a read-only row under
 * [identifierLabel] with Edit to go back, which a screen reader calls [editDescription]. [password] is what is typed,
 * held by the caller ([onPasswordChange]) so a rotation keeps it, and never saved. [onContinue] receives the
 * password exactly as typed, never trimmed. The field keeps it, hidden, while the request is on its way, and the caller
 * empties it when the server rejects it, so a rejected password can't be sent again by a second tap and none is left
 * on screen. How the field hides and guards it is [PasswordField]'s.
 *
 * [errorMessage] comes from the server and hides once the user types again. With [onSendCode], Continue sits under the
 * field, then "OR" and a button for a code, which counts down while [sendCodeSecondsLeft] is above zero; without it,
 * Continue stays at the bottom. Only the button that was tapped spins ([isLoading] for Continue, [isSendingCode] for
 * the code), and both are off while either request is on its way.
 */
@Composable
internal fun LoginPasswordScreen(
    onContinue: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    identifierLabel: String,
    editDescription: String,
    identifier: String,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.embedded_login_password_title),
    isLoading: Boolean = false,
    isSendingCode: Boolean = false,
    errorMessage: String? = null,
    onEdit: (() -> Unit)? = null,
    onSendCode: (() -> Unit)? = null,
    sendCodeTitle: String = stringResource(R.string.embedded_login_send_code),
    @DrawableRes sendCodeIcon: Int = R.drawable.ic_email,
    sendCodeSecondsLeft: Int = 0,
) {
    val isBusy = isLoading || isSendingCode
    val serverError = rememberDismissibleError(errorMessage)
    val activeError = serverError.message

    val submit = {
        // Done on the keyboard bypasses the button's guards.
        if (!isBusy && password.isNotEmpty()) onContinue(password)
    }
    val passwordLabel = stringResource(R.string.embedded_login_password_label)

    FlowStepLayout(
        modifier = modifier,
        pageDescription = { FlowScreenHeader(title = title) },
        content = {
            LoginIdentifierRow(
                label = identifierLabel,
                editDescription = editDescription,
                value = identifier,
                isEditEnabled = !isBusy,
                onEdit = onEdit,
            )
            Spacer(Modifier.height(Auth0Theme.dimensions.spacingLg))
            LoginFieldLabel(passwordLabel)
            PasswordField(
                password = password,
                onPasswordChange = {
                    onPasswordChange(it)
                    serverError.dismiss()
                },
                contentDescription = passwordLabel,
                onDone = { submit() },
                isBusy = isBusy,
                isInvalid = activeError != null,
            )
            activeError?.let { LoginInlineError(it) }
        },
        primaryAction = {
            FlowPrimaryButton(
                title = stringResource(R.string.embedded_login_continue),
                onClick = { submit() },
                isLoading = isLoading,
                enabled = password.isNotEmpty() && !isBusy,
                clearsFocus = false,
            )
        },
        secondaryAction = onSendCode?.let { sendCode ->
            {
                Column {
                    LoginMethodDivider()
                    Spacer(Modifier.height(Auth0Theme.dimensions.spacingSm))
                    LoginAlternativeButton(
                        title = if (sendCodeSecondsLeft > 0) {
                            stringResource(
                                R.string.embedded_login_code_available_in,
                                sendCodeTitle,
                                sendCodeSecondsLeft,
                            )
                        } else {
                            sendCodeTitle
                        },
                        icon = sendCodeIcon,
                        onClick = sendCode,
                        enabled = !isBusy && sendCodeSecondsLeft == 0,
                        isLoading = isSendingCode,
                    )
                }
            }
        },
        // Under the field with a code on offer; alone, Continue stays at the bottom.
        pinActionsToBottom = onSendCode == null,
    )
}
