package com.auth0.universalcomponents.presentation.ui.components.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.theme.Auth0Theme
import com.auth0.universalcomponents.theme.HAIRLINE

/*
 * The sheet as it draws over a screen, on a 402 by 874 dp phone, without its window: what is inside the window is what
 * the user sees. The words are samples.
 */

private const val SCRIM_ALPHA = 0.32f
private const val SCREEN_WIDTH_DP = 402
private const val SCREEN_HEIGHT_DP = 874
private const val MANY_ROWS = 12

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetOverScreen(
    isLocked: Boolean = false,
    scrollable: Boolean = true,
    contentSpacing: Dp = Auth0Theme.dimensions.spacingLg,
    footer: (@Composable Auth0BottomSheetScope.() -> Unit)? = null,
    content: @Composable Auth0BottomSheetScope.() -> Unit,
) {
    val scope = Auth0BottomSheetScope(
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        coroutineScope = rememberCoroutineScope(),
        closeState = remember { Auth0BottomSheetCloseState(onDismissed = {}) },
        isDismissLocked = { isLocked },
    )
    Auth0Theme {
        Box(modifier = Modifier.fillMaxSize().background(Auth0Theme.colors.backgroundLayerBase)) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = SCRIM_ALPHA)))
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(auth0BottomSheetShape())
                    .background(Auth0Theme.colors.backgroundLayerTop),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Auth0DragHandle()
                Auth0SheetBody(
                    scope = scope,
                    scrollable = scrollable,
                    contentSpacing = contentSpacing,
                    footer = footer,
                    content = content,
                )
            }
        }
    }
}

@Composable
private fun SampleRows(count: Int): List<Auth0BottomSheetOption> {
    val painters = listOf(
        painterResource(R.drawable.ic_authenticator),
        painterResource(R.drawable.ic_mfa_sms),
        painterResource(R.drawable.ic_recovery_code),
        painterResource(R.drawable.ic_device),
    )
    return List(count) { index ->
        Auth0BottomSheetOption(
            icon = painters[index % painters.size],
            title = "Option ${index + 1}",
            subtitle = "A line that says what it does",
            onClick = {},
        )
    }
}

@Composable
private fun SampleField(label: String) {
    val colors = Auth0Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingMd)) {
        Text(text = label, style = Auth0Theme.typography.label, color = colors.textBold)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(Auth0Theme.sizes.codeContainerHeight)
                .clip(Auth0Theme.shapes.medium)
                .background(colors.backgroundLayerTop)
                .border(HAIRLINE, colors.borderDefault, Auth0Theme.shapes.medium),
        )
    }
}

@Composable
private fun SampleButton(text: String) {
    val colors = Auth0Theme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(Auth0Theme.sizes.buttonHeight)
            .clip(Auth0Theme.shapes.medium)
            .background(colors.backgroundPrimary),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = Auth0Theme.typography.label, color = colors.textOnPrimary)
    }
}

@Composable
private fun Auth0BottomSheetScope.SampleForm() {
    CloseButton(contentDescription = "Close")
    Header(title = "A form in a sheet", subtitle = "The button is pinned under the content.")
    SampleField(label = "A field")
}

@Preview(name = "Rows (factor list)", widthDp = SCREEN_WIDTH_DP, heightDp = SCREEN_HEIGHT_DP)
@Composable
private fun RowsSheetPreview() = SheetOverScreen(contentSpacing = Auth0Theme.dimensions.spacingXs) {
    Header(title = "Choose a way")
    Options(SampleRows(count = 4))
}

@Preview(name = "Form with a pinned footer", widthDp = SCREEN_WIDTH_DP, heightDp = SCREEN_HEIGHT_DP)
@Composable
private fun FormSheetPreview() = SheetOverScreen(footer = { SampleButton("Continue") }) { SampleForm() }

@Preview(name = "Locked", widthDp = SCREEN_WIDTH_DP, heightDp = SCREEN_HEIGHT_DP)
@Composable
private fun LockedSheetPreview() = SheetOverScreen(isLocked = true, footer = { SampleButton("Continue") }) {
    SampleForm()
    Options(SampleRows(count = 2))
}

@Preview(name = "No close button (secure)", widthDp = SCREEN_WIDTH_DP, heightDp = SCREEN_HEIGHT_DP)
@Composable
private fun SecureSheetPreview() = SheetOverScreen(isLocked = true, footer = { SampleButton("Continue") }) {
    Header(title = "Nothing to dismiss", subtitle = "No close button, and the sheet cannot be swiped away.")
    SampleField(label = "A value to keep")
}

@Preview(name = "Tall content (scrolls)", widthDp = SCREEN_WIDTH_DP, heightDp = SCREEN_HEIGHT_DP)
@Composable
private fun TallSheetPreview() = SheetOverScreen(contentSpacing = Auth0Theme.dimensions.spacingXs) {
    CloseButton(contentDescription = "Close")
    Header(title = "More rows than fit")
    Options(SampleRows(count = MANY_ROWS))
}
