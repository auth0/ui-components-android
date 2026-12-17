package com.auth0.universalcomponents.presentation.ui.flow

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import com.auth0.universalcomponents.theme.Auth0Theme

// Edit fades while a request is on its way, as the rest of the screen does.
private const val EDIT_DISABLED_ALPHA = 0.4f
private const val EDIT_TAG = "edit"

/**
 * The page title, with an optional subtitle and "Edit" action, which is off (and faded) while [isEditEnabled] is false.
 * Edit follows the subtitle in the same line of text, so it wraps with a long email or number.
 * [bottomSpacing] overrides the gap to the content.
 * [subtitleFontFeatures] sets OpenType features for the subtitle only, such as `'calt' 0`.
 */
@Composable
internal fun FlowScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    editLabel: String? = null,
    onEdit: (() -> Unit)? = null,
    isEditEnabled: Boolean = true,
    bottomSpacing: Dp? = null,
    subtitleFontFeatures: String? = null,
) {
    val colors = Auth0Theme.colors
    val typography = Auth0Theme.typography
    val dimensions = Auth0Theme.dimensions
    Column(modifier = modifier.fillMaxWidth()) {
        Text(text = title, style = typography.body, color = colors.textBold)
        if (subtitle != null) {
            Spacer(Modifier.height(dimensions.spacingXs))
            val editColor = colors.textBold
            val line = remember(subtitle, subtitleFontFeatures, editLabel, onEdit, isEditEnabled, editColor) {
                subtitleWithEdit(subtitle, subtitleFontFeatures, editLabel, onEdit, isEditEnabled, editColor)
            }
            Text(text = line, style = typography.body, color = colors.textDefault)
        }
        val gap = bottomSpacing ?: if (subtitle == null) {
            dimensions.spacingXl + dimensions.spacingXxs
        } else {
            dimensions.spacingXxl + dimensions.spacingXs
        }
        Spacer(Modifier.height(gap))
    }
}

/** The [subtitle], then a space and the "Edit" link; with no [onEdit] or [editLabel] it is the subtitle alone. */
internal fun subtitleWithEdit(
    subtitle: String,
    fontFeatures: String?,
    editLabel: String?,
    onEdit: (() -> Unit)?,
    isEditEnabled: Boolean,
    editColor: Color,
): AnnotatedString = buildAnnotatedString {
    withStyle(SpanStyle(fontFeatureSettings = fontFeatures)) { append(subtitle) }
    if (editLabel == null || onEdit == null) return@buildAnnotatedString
    append(" ")
    val look = SpanStyle(fontWeight = FontWeight.SemiBold, color = editColor)
    if (isEditEnabled) {
        // Pressed or focused, Edit is underlined, as a link in a browser is.
        val feedback = look.copy(textDecoration = TextDecoration.Underline)
        val styles = TextLinkStyles(style = look, focusedStyle = feedback, pressedStyle = feedback)
        val link = LinkAnnotation.Clickable(tag = EDIT_TAG, styles = styles) { onEdit() }
        withLink(link) { append(editLabel) }
    } else {
        withStyle(look.copy(color = editColor.copy(alpha = EDIT_DISABLED_ALPHA))) { append(editLabel) }
    }
}
