package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * A toast: a short message, with an icon if its style has one, on a raised surface.
 *
 * This is the toast itself, with no placement or timing, so it can be composed anywhere. To show one over the current
 * screen, with the timing, motion and screen reader announcement the design asks for, use [Auth0ToastHost].
 *
 * The look is an [Auth0ToastStyle]: the design's success toast by default. Colors, type, spacing, shapes and sizes come
 * from [Auth0Theme].
 *
 * ```kotlin
 * Auth0Toast("Account created")
 * Auth0Toast("Saved", style = Auth0ToastStyle.Success.copy(icon = Auth0ToastIcon.Vector(Icons.Filled.Info)))
 * Auth0Toast("Copied", style = Auth0ToastStyle.Notice)
 * ```
 *
 * Use the success style for a completed step that needs no decision ("Email verified"). A toast is not for errors, or
 * for anything the user must read or act on, and it holds no actions.
 *
 * @param message Sentence case, no full stop: the object and the result ("Phone number verified").
 * @param style How it looks. The default is the design's success toast.
 */
@Composable
public fun Auth0Toast(
    message: String,
    modifier: Modifier = Modifier,
    style: Auth0ToastStyle = Auth0ToastStyle.Success,
) {
    ToastContent(text = message, style = style, modifier = modifier)
}

/** [Auth0Toast] that also tells how many lines the words took, which [ToastPresenter] needs to decide how long it rests. */
@Composable
internal fun ToastContent(
    text: String,
    style: Auth0ToastStyle,
    modifier: Modifier = Modifier,
    onLineCount: (Int) -> Unit = {},
) {
    val colors = Auth0Theme.colors
    val dimensions = Auth0Theme.dimensions
    val sizes = Auth0Theme.sizes
    val isCard = style.layout == Auth0ToastStyle.Layout.Card
    val surface = style.background(colors)

    // The card is the design's toast: full width up to a limit, at least 56 dp high, lifted. The compact one is only as
    // big as its words, with smaller corners and no shadow.
    val shape = if (isCard) Auth0Theme.shapes.large else Auth0Theme.shapes.small
    // What goes outside the background, the background, then what goes inside it.
    val outside = if (isCard) {
        Modifier
            .widthIn(max = sizes.toastMaxWidth)
            .fillMaxWidth()
            .shadow(ToastElevation, shape)
    } else {
        Modifier
    }
    val inside = if (isCard) {
        Modifier
            .heightIn(min = sizes.toastMinHeight)
            .padding(horizontal = dimensions.spacingMd, vertical = dimensions.spacingSm)
    } else {
        Modifier.padding(dimensions.spacingMd)
    }
    val frame = outside.background(surface, shape).then(inside)

    Row(
        // One thing to a screen reader: the words. The icon says nothing the words don't.
        modifier = modifier.then(frame).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(dimensions.spacingSm),
    ) {
        style.icon?.let { icon ->
            // Grows with the user's text size, so the icon keeps up with the words: 24 dp is 24 sp here.
            val iconSize = with(LocalDensity.current) { sizes.iconMedium.value.sp.toDp() }
            Icon(
                painter = icon.painter(),
                contentDescription = null,
                tint = if (icon.tinted) style.iconColor(colors) else Color.Unspecified,
                modifier = Modifier.size(iconSize),
            )
        }
        Text(
            text = text,
            style = style.layout.typography(Auth0Theme.typography),
            color = style.foreground(colors),
            maxLines = ToastBehavior.MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { onLineCount(it.lineCount) },
            modifier = if (isCard) Modifier.weight(1f) else Modifier,
        )
    }
}

@Composable
private fun Auth0ToastIcon.painter(): Painter = when (this) {
    is Auth0ToastIcon.Resource -> painterResource(id)
    is Auth0ToastIcon.Vector -> rememberVectorPainter(imageVector)
}

/** The card's lift, close to the design's soft drop shadow (a tight one and a wide one, 8 down). */
private val ToastElevation = 8.dp
