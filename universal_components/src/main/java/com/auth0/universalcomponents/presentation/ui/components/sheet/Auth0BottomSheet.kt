package com.auth0.universalcomponents.presentation.ui.components.sheet

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.presentation.ui.flow.HAIRLINE
import com.auth0.universalcomponents.theme.Auth0Theme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DISABLED_ALPHA = 0.4f

/**
 * One row of [Auth0BottomSheetScope.Options]. Tapping it closes the sheet, then runs [onClick]. [iconTint] null means
 * the bold text colour; pass [Color.Unspecified] to keep a coloured icon as it is. [subtitleFontFeatures] is for a
 * subtitle that shows a masked number.
 */
internal data class Auth0BottomSheetOption(
    val icon: Painter,
    val title: String,
    val onClick: () -> Unit,
    val subtitle: String? = null,
    val enabled: Boolean = true,
    val iconTint: Color? = null,
    val subtitleFontFeatures: String? = null,
)

/**
 * A modal sheet built from parts: put [Auth0BottomSheetScope.CloseButton], [Auth0BottomSheetScope.Header],
 * [Auth0BottomSheetScope.Options] or any content of your own in [content]. It holds no words and knows no journey.
 * It fits its content. Swiping down, tapping outside and Back close it; [onDismissRequest] must then remove it.
 *
 * @param isDismissLocked True while a request runs: swiping down, tapping outside and Back do nothing, and the close
 * button stays in place, dimmed. Closing then would leave the request with no screen to report to. The host can still
 * close the sheet itself, with [Auth0BottomSheetScope.dismiss] or by leaving the composition.
 * @param scrollable True to scroll [content] when it is taller than the sheet. Pass false when the content scrolls by
 * itself, such as a `LazyColumn`.
 * @param footer Pinned under the content, above the keyboard, so a button stays in view while the content scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Auth0BottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    isDismissLocked: Boolean = false,
    scrollable: Boolean = true,
    footer: (@Composable Auth0BottomSheetScope.() -> Unit)? = null,
    content: @Composable Auth0BottomSheetScope.() -> Unit,
) {
    val onDismiss by rememberUpdatedState(onDismissRequest)
    val isLocked by rememberUpdatedState(isDismissLocked)
    val closeState = remember { Auth0BottomSheetCloseState(onDismissed = { onDismiss() }) }
    // The lock stops the user, not a close the host began: a veto during our own hide would leave the sheet half-closed.
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target -> target != SheetValue.Hidden || !isLocked || closeState.isClosing },
    )
    val coroutineScope = rememberCoroutineScope()
    val scope = remember(sheetState, coroutineScope, closeState) {
        Auth0BottomSheetScope(
            sheetState = sheetState,
            coroutineScope = coroutineScope,
            closeState = closeState,
            isDismissLocked = { isLocked },
        )
    }
    ModalBottomSheet(
        onDismissRequest = {
            // Back on Android 13+ reaches here even while locked, because the system registers its handler once.
            if (isLocked && !closeState.isClosing) {
                coroutineScope.launch { sheetState.show() }
            } else {
                closeState.finish()
            }
        },
        modifier = modifier,
        sheetState = sheetState,
        shape = Auth0Theme.shapes.extraLarge.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
        containerColor = Auth0Theme.colors.backgroundLayerTop,
        contentColor = Auth0Theme.colors.textBold,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !isDismissLocked),
    ) {
        val dimensions = Auth0Theme.dimensions
        Column(modifier = Modifier.fillMaxWidth().imePadding()) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(
                        start = dimensions.spacingLg,
                        end = dimensions.spacingLg,
                        bottom = if (footer == null) dimensions.spacingLg else 0.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(dimensions.spacingLg),
            ) {
                scope.content()
            }
            if (footer != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = dimensions.spacingLg,
                            end = dimensions.spacingLg,
                            top = dimensions.spacingMd,
                            bottom = dimensions.spacingLg,
                        ),
                    verticalArrangement = Arrangement.spacedBy(dimensions.spacingSm),
                ) {
                    scope.footer()
                }
            }
        }
    }
}

/** The parts of an [Auth0BottomSheet], and [dismiss] to close it from any of them. */
@OptIn(ExperimentalMaterial3Api::class)
internal class Auth0BottomSheetScope(
    private val sheetState: SheetState,
    private val coroutineScope: CoroutineScope,
    private val closeState: Auth0BottomSheetCloseState,
    private val isDismissLocked: () -> Boolean,
) {
    /**
     * Hides the sheet with its animation, then tells the host and runs [then]. Works while the sheet is locked, since
     * the lock is for the user. Returns false, and drops [then], when the sheet is already closing or closed.
     */
    fun dismiss(then: () -> Unit = {}): Boolean {
        if (!closeState.begin(then)) return false
        coroutineScope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                closeState.finish()
            } else {
                coroutineScope.launch { abandonCloseIfSheetStaysOpen() }
            }
        }
        return true
    }

    /**
     * Our hide was cut short, by a touch on the sheet or by the Material sheet's own hide. Wait for the sheet to
     * settle: if it is hidden the Material sheet reports the close, and if it is open again this close is over, so
     * the next tap works and the old action does not fire later.
     */
    private suspend fun abandonCloseIfSheetStaysOpen() {
        snapshotFlow { sheetState.currentValue == sheetState.targetValue }.first { it }
        if (sheetState.isVisible) closeState.cancel()
    }

    /** A round close button at the start of the sheet. While the sheet is locked it stays, dimmed, and ignores taps. */
    @Composable
    fun CloseButton(contentDescription: String, modifier: Modifier = Modifier) {
        val isLocked = isDismissLocked()
        val colors = Auth0Theme.colors
        IconButton(
            onClick = { dismiss() },
            enabled = !isLocked,
            modifier = modifier.alpha(if (isLocked) DISABLED_ALPHA else 1f),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = colors.backgroundLayerBase,
                contentColor = colors.textBold,
                disabledContainerColor = colors.backgroundLayerBase,
                disabledContentColor = colors.textBold,
            ),
        ) {
            Icon(painter = painterResource(R.drawable.uc_close), contentDescription = contentDescription)
        }
    }

    /**
     * The title, read as a heading, and an optional line under it. [subtitleFontFeatures] is for a subtitle that
     * shows a masked number, so the font draws it the same at every size.
     */
    @Composable
    fun Header(
        title: String,
        modifier: Modifier = Modifier,
        subtitle: String? = null,
        subtitleFontFeatures: String? = null,
    ) {
        val colors = Auth0Theme.colors
        val typography = Auth0Theme.typography
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingXs)) {
            Text(
                text = title,
                style = typography.titleLarge,
                color = colors.textBold,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = typography.body.withFontFeatures(subtitleFontFeatures),
                    color = colors.textDefault,
                )
            }
        }
    }

    /** The rows, with a divider between each two. */
    @Composable
    fun Options(options: List<Auth0BottomSheetOption>, modifier: Modifier = Modifier) {
        Column(modifier = modifier) {
            options.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider(thickness = HAIRLINE, color = Auth0Theme.colors.borderSubtle)
                OptionRow(option)
            }
        }
    }

    @Composable
    private fun OptionRow(option: Auth0BottomSheetOption) {
        val colors = Auth0Theme.colors
        val dimensions = Auth0Theme.dimensions
        val onClick by rememberUpdatedState(option.onClick)
        // A row is a way out of the sheet, so it waits with the rest while a request runs.
        val isEnabled = option.enabled && !isDismissLocked()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable(enabled = isEnabled, role = Role.Button) { dismiss(then = { onClick() }) }
                .alpha(if (isEnabled) 1f else DISABLED_ALPHA)
                .padding(vertical = dimensions.spacingSm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(dimensions.spacingMd),
        ) {
            Icon(
                painter = option.icon,
                contentDescription = null,
                tint = option.iconTint ?: colors.textBold,
                modifier = Modifier.size(Auth0Theme.sizes.iconMedium),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = option.title, style = Auth0Theme.typography.label, color = colors.textBold)
                if (!option.subtitle.isNullOrBlank()) {
                    Text(
                        text = option.subtitle,
                        style = Auth0Theme.typography.helper.withFontFeatures(option.subtitleFontFeatures),
                        color = colors.textDefault,
                    )
                }
            }
        }
    }
}

/** This style with [features] as its font features; a null [features] leaves the theme's own. */
private fun TextStyle.withFontFeatures(features: String?): TextStyle =
    if (features == null) this else copy(fontFeatureSettings = features)
