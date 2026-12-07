package com.auth0.universalcomponents.presentation.ui.flow

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import com.auth0.universalcomponents.presentation.ui.components.CircularLoader
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * A centred text action under the main button, like "Choose another device" or Resend; the full width is the tap
 * target. Its colour fades between enabled and disabled. While [isLoading] a spinner takes the place of the words, which
 * a screen reader still says, and the action is off. [onClickLabel] is what a screen reader says the action does.
 */
@Composable
internal fun FlowTextButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: TextStyle = Auth0Theme.typography.label,
    isLoading: Boolean = false,
    onClickLabel: String? = null,
) {
    val colors = Auth0Theme.colors
    val color by animateColorAsState(
        targetValue = if (enabled || isLoading) colors.textBold else colors.textDisabled,
        label = "textButtonColor",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(Auth0Theme.shapes.large)
            .clickable(
                enabled = enabled && !isLoading,
                onClickLabel = onClickLabel,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            CircularLoader(
                modifier = Modifier.size(Auth0Theme.sizes.iconSmall).semantics { contentDescription = title },
                color = color,
            )
        } else {
            Text(text = title, style = style, color = color)
        }
    }
}
