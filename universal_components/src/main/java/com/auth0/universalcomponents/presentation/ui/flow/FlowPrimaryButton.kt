package com.auth0.universalcomponents.presentation.ui.flow

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import com.auth0.universalcomponents.presentation.ui.components.GradientButton
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * The main call-to-action, drawn with the library's shared button; it grows with large text. It takes the focus (and the
 * keyboard) away unless [clearsFocus] is false. A [icon] is drawn in front of the title, in the title's colour.
 */
@Composable
internal fun FlowPrimaryButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    clearsFocus: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    val focusManager = LocalFocusManager.current
    GradientButton(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Auth0Theme.sizes.buttonHeight),
        isLoading = isLoading,
        enabled = enabled,
        onClick = {
            if (clearsFocus) focusManager.clearFocus()
            onClick()
        },
    ) {
        // The button lays its content out in a row, so the icon and the title sit side by side.
        if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(Auth0Theme.sizes.iconSmall),
            )
            Spacer(Modifier.width(Auth0Theme.dimensions.spacingXs))
        }
        Text(text = title, style = Auth0Theme.typography.label)
    }
}
