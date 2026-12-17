package com.auth0.universalcomponents.feature.mfachallenge.presentation.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.auth0.universalcomponents.presentation.ui.components.sheet.Auth0BottomSheetScope
import com.auth0.universalcomponents.presentation.ui.flow.FlowStepLayout
import com.auth0.universalcomponents.theme.Auth0Theme

/** The code boxes of the sheet are 49 by 53 pt in the design: a little less tall than the challenge's. */
internal const val SHEET_BOX_ASPECT_RATIO = 49f / 53f

/**
 * The slots of a step: the screen's own layout, or, given a [sheet], that sheet's content. In a sheet the slots follow one
 * another at the sheet's own spacing, and the text action under the button sits as close as its 48 dp target allows.
 */
@Composable
internal fun StepSlotsLayout(
    sheet: Auth0BottomSheetScope?,
    modifier: Modifier,
    pageDescription: @Composable () -> Unit,
    content: @Composable () -> Unit,
    primaryAction: @Composable () -> Unit,
    secondaryAction: (@Composable () -> Unit)?,
) {
    if (sheet == null) {
        FlowStepLayout(
            modifier = modifier,
            pageDescription = pageDescription,
            content = content,
            primaryAction = primaryAction,
            secondaryAction = secondaryAction,
            pinActionsToBottom = false,
        )
    } else {
        Column { pageDescription() }
        Column { content() }
        Column { primaryAction() }
        secondaryAction?.let { Column(modifier = Modifier.offset(y = -Auth0Theme.dimensions.spacingSm)) { it() } }
    }
}
