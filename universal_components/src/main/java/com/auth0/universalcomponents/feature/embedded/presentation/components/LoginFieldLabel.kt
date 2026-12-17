package com.auth0.universalcomponents.feature.embedded.presentation.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import com.auth0.universalcomponents.theme.Auth0Theme

/** The label above a field, followed by [gap] to the field. A screen reader says [description] instead, when given. */
@Composable
internal fun LoginFieldLabel(
    text: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    gap: Dp = Auth0Theme.dimensions.spacingMd,
) {
    Text(
        text = text,
        style = Auth0Theme.typography.label,
        color = Auth0Theme.colors.textBold,
        modifier = if (description == null) modifier else modifier.semantics { contentDescription = description },
    )
    Spacer(Modifier.height(gap))
}
