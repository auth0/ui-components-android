package com.auth0.universalcomponents.presentation.ui.components.sheet

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The most of the screen's height a sheet takes: what is left, the top 12.5%, shows the screen's own bar. */
internal const val MAX_HEIGHT_FRACTION = 0.875f

/** The tallest a sheet gets on a screen [screenHeight] high; its content scrolls beyond that. */
internal fun sheetMaxHeight(screenHeight: Dp): Dp = screenHeight * MAX_HEIGHT_FRACTION

/**
 * The least height the content needs to fill a sheet that is [fraction] of the screen high, once [chrome], the grabber and
 * the bottom margin, is taken off.
 */
internal fun contentMinHeight(screenHeight: Dp, fraction: Float, chrome: Dp): Dp =
    (screenHeight * fraction - chrome).coerceAtLeast(0.dp)
