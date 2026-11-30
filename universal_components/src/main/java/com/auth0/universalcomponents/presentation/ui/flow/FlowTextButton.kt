package com.auth0.universalcomponents.presentation.ui.flow

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * A centred text action under the main button, like "Choose another device" or Resend; the full width is the tap
 * target. Its colour fades between enabled and disabled, unless a [color] says otherwise for a link.
 */
@Composable
internal fun FlowTextButton(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: TextStyle = Auth0Theme.typography.label,
    color: Color = Color.Unspecified,
) {
    val colors = Auth0Theme.colors
    val textColor by animateColorAsState(
        targetValue = when {
            !enabled -> colors.textDisabled
            color.isSpecified -> color
            else -> colors.textBold
        },
        label = "textButtonColor",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(Auth0Theme.shapes.large)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = title, style = style, color = textColor)
    }
}
