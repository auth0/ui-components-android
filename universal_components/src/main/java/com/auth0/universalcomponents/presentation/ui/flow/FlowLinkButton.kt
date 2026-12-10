package com.auth0.universalcomponents.presentation.ui.flow

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * A [FlowTextButton] in the link colour, for the way out under the main button, like "Continue without a passkey". It is
 * at least as tall as the main button above it, and its spinner is gray, not the link colour.
 */
@Composable
internal fun FlowLinkButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: TextStyle = Auth0Theme.typography.label,
    isLoading: Boolean = false,
    onClickLabel: String? = null,
) {
    FlowTextButton(
        title = title,
        onClick = onClick,
        modifier = modifier.heightIn(min = Auth0Theme.sizes.buttonHeight),
        enabled = enabled,
        style = style,
        isLoading = isLoading,
        onClickLabel = onClickLabel,
        color = Auth0Theme.colors.foregroundLinkPrimary,
        loaderColor = Auth0Theme.colors.textDefault,
    )
}
