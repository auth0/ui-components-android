package com.auth0.universalcomponents.presentation.ui.components.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import com.auth0.universalcomponents.theme.Auth0Color
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * True inside a sheet. Its controls sit on the sheet's own surface, which is not the screen's base layer they are drawn
 * for, so a control asks [sheetControlColors] whether it needs other colors there. Outside a sheet it is false, and
 * every control looks as it always did.
 */
internal val LocalOnSheetSurface = compositionLocalOf { false }

/**
 * The colors of a control (a field, a box, a choice, a divider) on a dark sheet. The sheet is the top layer there, as light
 * as the layer a field is usually drawn in and as its border, so the field would vanish. A field takes the base layer, the
 * darkest, and an outline that shows on both: the bold border, which is lighter than either.
 *
 * @property fill The inside of a field or box.
 * @property border Its outline, and a divider.
 * @property focusedBorder Its outline while it has focus, a step lighter.
 */
@Immutable
internal class SheetControlColors(val fill: Color, val border: Color, val focusedBorder: Color)

/**
 * What a control on a dark sheet is drawn with, or null when it is not on a sheet or the sheet is light, where the control
 * keeps the colors it always had (a white field on a white sheet is outlined by its own border).
 */
@Composable
internal fun sheetControlColors(onSheet: Boolean = LocalOnSheetSurface.current): SheetControlColors? =
    sheetControlColorsFor(Auth0Theme.colors, onSheet)

/** [sheetControlColors] for the given [colors], which a test can ask without a composition. */
internal fun sheetControlColorsFor(colors: Auth0Color, onSheet: Boolean): SheetControlColors? =
    if (onSheet && colors.isDark) {
        SheetControlColors(
            fill = colors.backgroundLayerBase,
            border = colors.borderBold,
            focusedBorder = colors.textDefault,
        )
    } else {
        null
    }

/** The color of a divider between rows on a sheet: the usual hairline, or on a dark sheet one that shows on it. */
@Composable
internal fun sheetDividerColor(): Color = sheetControlColors()?.border ?: Auth0Theme.colors.borderSubtle
