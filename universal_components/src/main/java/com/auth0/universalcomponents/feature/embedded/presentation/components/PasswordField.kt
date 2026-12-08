package com.auth0.universalcomponents.feature.embedded.presentation.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.presentation.ui.utils.SecureWindow
import com.auth0.universalcomponents.theme.Auth0Theme

private const val EYE_DISABLED_ALPHA = 0.4f

/**
 * A password field with the eye that shows it. [password] is held by the caller, and [onPasswordChange] is only called
 * while nothing is on its way ([isBusy]); the field isn't turned off then, because a disabled field loses focus. A
 * screen reader names it [contentDescription]. The text is hidden again when a request starts and the moment the app is
 * paused (the recent-apps preview is taken before the screen stops); a system dialog, a biometric prompt or another app
 * taking the focus in split screen pause it too. The field is focused again once a request came back. While the text
 * is readable, the Activity's window is kept out of screenshots, screen recordings and that preview
 * ([SecureWindow]); hidden, it needs none. Done on the keyboard calls [onDone] and keeps the keyboard up.
 */
@Composable
internal fun PasswordField(
    password: String,
    onPasswordChange: (String) -> Unit,
    contentDescription: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    isBusy: Boolean = false,
    isInvalid: Boolean = false,
    placeholder: String? = null,
) {
    val colors = Auth0Theme.colors
    var isShown by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val hiddenText = remember { PasswordVisualTransformation() }

    // Not left readable on screen for the next attempt. Once a request has come back the field takes the focus again,
    // ready for another try; the first time, the field takes it itself when it appears.
    var wasBusy by remember { mutableStateOf(false) }
    LaunchedEffect(isBusy) {
        if (isBusy) isShown = false else if (wasBusy) focusRequester.requestFocus()
        wasBusy = isBusy
    }
    // Not in the app switcher's preview either: it is taken as the app is paused, before it stops, and hiding the text
    // takes a frame. So the window is also kept out of the preview, and of screenshots, for as long as the text is readable.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { isShown = false }
    if (isShown) SecureWindow()

    val showPassword = stringResource(R.string.embedded_login_show_password)
    val hidePassword = stringResource(R.string.embedded_login_hide_password)
    LoginInputField(
        value = password,
        // What is typed while a request is on its way is ignored.
        onValueChange = { if (!isBusy) onPasswordChange(it) },
        // The visible label is a separate node, so TalkBack would land on an unnamed edit box.
        modifier = modifier.semantics { this.contentDescription = contentDescription },
        isInvalid = isInvalid,
        keyboardType = KeyboardType.Password,
        placeholder = placeholder,
        trailing = {
            // The outlined eye, in the quiet text colour; it fades with the rest while a request is on its way.
            IconButton(
                onClick = { isShown = !isShown },
                enabled = !isBusy,
                modifier = Modifier.padding(end = Auth0Theme.dimensions.spacingSm),
            ) {
                Icon(
                    imageVector = if (isShown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (isShown) hidePassword else showPassword,
                    tint = colors.textDefault.copy(alpha = if (isBusy) EYE_DISABLED_ALPHA else 1f),
                    modifier = Modifier.size(Auth0Theme.sizes.iconMedium),
                )
            }
        },
        visualTransformation = if (isShown) VisualTransformation.None else hiddenText,
        onDone = onDone,
        focusRequester = focusRequester,
        // The keyboard stays up through the request, so a rejection does not make the screen jump twice.
        clearFocusOnDone = false,
    )
}
