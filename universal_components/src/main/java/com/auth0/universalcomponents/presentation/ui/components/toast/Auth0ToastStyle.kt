package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.theme.Auth0Color
import com.auth0.universalcomponents.theme.Auth0Typography

/**
 * The picture before a toast's words. [tinted] icons take the style's [Auth0ToastStyle.iconColor]; any other keeps its
 * own colors. A screen reader doesn't read the icon, so the words must say what it says.
 */
public sealed interface Auth0ToastIcon {

    public val tinted: Boolean

    /** A drawable resource. */
    public data class Resource(@param:DrawableRes val id: Int, override val tinted: Boolean = true) : Auth0ToastIcon

    /** A vector, such as one of the Material icons. */
    public data class Vector(val imageVector: ImageVector, override val tinted: Boolean = true) : Auth0ToastIcon
}

/**
 * How a toast looks: its icon, colors and shape. [Success] is the design's toast, and [Notice] is a small one in the
 * brand's primary colors with no icon. Start from either and change what you need, or build your own:
 *
 * ```kotlin
 * val saved = Auth0ToastStyle.Success.copy(icon = Auth0ToastIcon.Vector(Icons.Filled.Info))
 *
 * val warning = Auth0ToastStyle(
 *     icon = Auth0ToastIcon.Vector(Icons.Filled.Warning),
 *     iconColor = { Color(0xFFFF9500) },
 * )
 * ```
 *
 * Colors are given as a function of the active [Auth0Color], so a style follows a custom theme and dark mode, or
 * ignores both by returning a fixed color.
 */
public class Auth0ToastStyle(
    /** Shown before the words, or null for none. */
    public val icon: Auth0ToastIcon? = null,
    /** The color of a tinted icon. */
    public val iconColor: (Auth0Color) -> Color = { it.foregroundSuccess },
    /** The surface behind the words. */
    public val background: (Auth0Color) -> Color = { it.backgroundLayerTop },
    /** The words. */
    public val foreground: (Auth0Color) -> Color = { it.textBold },
    public val layout: Layout = Layout.Card,
) {

    /** A copy with what you pass changed. */
    public fun copy(
        icon: Auth0ToastIcon? = this.icon,
        iconColor: (Auth0Color) -> Color = this.iconColor,
        background: (Auth0Color) -> Color = this.background,
        foreground: (Auth0Color) -> Color = this.foreground,
        layout: Layout = this.layout,
    ): Auth0ToastStyle = Auth0ToastStyle(icon, iconColor, background, foreground, layout)

    /** How big and how heavy the toast is. */
    public enum class Layout {
        /** The design's toast: full width up to a limit, at least 56 dp high, a raised surface with a shadow. */
        Card,

        /** A small toast that is only as big as its words: smaller type and corners, no shadow. */
        Compact,
    }

    public companion object {

        /** The design's success toast: a green check on a raised white surface (dark in dark mode). */
        public val Success: Auth0ToastStyle = Auth0ToastStyle(
            icon = Auth0ToastIcon.Resource(R.drawable.ic_toast_success),
        )

        /** A small toast in the brand's primary colors, with no icon: "Copied". */
        public val Notice: Auth0ToastStyle = Auth0ToastStyle(
            background = { it.backgroundPrimary },
            foreground = { it.textOnPrimary },
            layout = Layout.Compact,
        )
    }
}

/** The type of the words. */
internal fun Auth0ToastStyle.Layout.typography(typography: Auth0Typography): TextStyle = when (this) {
    Auth0ToastStyle.Layout.Card -> typography.label
    Auth0ToastStyle.Layout.Compact -> typography.helper
}
