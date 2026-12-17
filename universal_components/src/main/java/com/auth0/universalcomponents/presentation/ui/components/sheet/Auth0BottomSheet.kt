package com.auth0.universalcomponents.presentation.ui.components.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.theme.Auth0Dimensions
import com.auth0.universalcomponents.theme.Auth0Theme
import com.auth0.universalcomponents.theme.HAIRLINE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DISABLED_ALPHA = 0.4f

/**
 * The sheet's title in SemiBold, as the title token defines. The app's Inter is one variable file whose weights are not
 * applied, so the weight axis is set here, for this one text.
 */
@OptIn(ExperimentalTextApi::class)
private val SheetTitleFont = FontFamily(
    Font(
        R.font.inter,
        FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(FontWeight.SemiBold.weight)),
    ),
)

/** The sheet's corners: round at the top, square where the sheet meets the bottom of the screen. */
@Composable
internal fun auth0BottomSheetShape() =
    Auth0Theme.shapes.extraLarge.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize)

/**
 * One row of [Auth0BottomSheetScope.Options]. Tapping it closes the sheet, then runs [onClick]. [iconTint] null means
 * the bold text colour; pass [Color.Unspecified] to keep a coloured icon as it is. [subtitleFontFeatures] is for a
 * subtitle that shows a masked number. A row holds a [Painter] and a lambda, so build the list with `remember` where the
 * screen recomposes often; a new list on every pass stops [Auth0BottomSheetScope.Options] from skipping.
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
 * It fits its content, up to [MAX_HEIGHT_FRACTION] of the screen, and scrolls beyond that. Swiping down, tapping outside
 * and Back close it; [onDismissRequest] must then remove it. A sheet that has closed stays closed and ignores every later
 * tap, so show it with `if (isOpen) Auth0BottomSheet(...)` and clear `isOpen` in [onDismissRequest], rather than keeping
 * it composed and hiding it another way.
 *
 * The keyboard is handled by the sheet's body: it pads for the keyboard itself, so [footer] stays above it and the sheet
 * sits right on top of it. Content that changes while the sheet stays open changes the sheet's height
 * with it.
 *
 * @param isDismissLocked True while a request runs: swiping down, tapping outside and Back do nothing, and the close
 * button stays in place, dimmed. Closing then would leave the request with no screen to report to. The host can still
 * close the sheet itself, with [Auth0BottomSheetScope.dismiss] or by leaving the composition.
 * @param isSecure True to keep the sheet out of screenshots and the recent-apps preview. The sheet has a window of its
 * own, which the app's secure window does not cover.
 * @param scrollable True to scroll [content] when it is taller than the sheet. Pass false when the content scrolls by
 * itself, such as a `LazyColumn`.
 * @param contentSpacing The gap between the parts of [content]. A sheet of rows and a title sits closer than a form.
 * @param header Pinned above [content], so a close button and a title stay in reach while [content] scrolls, at large text
 * sizes or with tall content.
 * @param footer Pinned under the content, above the keyboard, so a button stays in view while the content scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Auth0BottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    isDismissLocked: Boolean = false,
    isSecure: Boolean = false,
    scrollable: Boolean = true,
    contentSpacing: Dp = Auth0Theme.dimensions.spacingLg,
    header: (@Composable Auth0BottomSheetScope.() -> Unit)? = null,
    footer: (@Composable Auth0BottomSheetScope.() -> Unit)? = null,
    content: @Composable Auth0BottomSheetScope.() -> Unit,
) {
    val onDismiss by rememberUpdatedState(onDismissRequest)
    val isLocked by rememberUpdatedState(isDismissLocked)
    val closeState = remember { Auth0BottomSheetCloseState(onDismissed = { onDismiss() }) }
    // The lock stops the user, not a close the host began: a veto during our own hide would leave the sheet half-closed.
    // Remembered, because the sheet state uses this lambda as a key for its saved state.
    val confirmValueChange: (SheetValue) -> Boolean = remember(closeState) {
        fun(target: SheetValue) = target != SheetValue.Hidden || !isLocked || closeState.isClosing
    }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = confirmValueChange,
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
        shape = auth0BottomSheetShape(),
        containerColor = Auth0Theme.colors.backgroundLayerTop,
        contentColor = Auth0Theme.colors.textBold,
        dragHandle = { Auth0DragHandle() },
        properties = ModalBottomSheetProperties(
            securePolicy = if (isSecure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
            shouldDismissOnBackPress = !isDismissLocked,
        ),
    ) {
        Auth0SheetBody(
            scope = scope,
            scrollable = scrollable,
            contentSpacing = contentSpacing,
            header = header,
            footer = footer,
            content = content,
        )
    }
}

/**
 * What is inside the sheet's window: the content, scrolling when it is taller than the sheet, and the footer under it.
 * Apart from the window it is the same wherever it is drawn, so a preview can draw it too.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SheetBodyLayout(
    scope: Auth0BottomSheetScope,
    scrollable: Boolean,
    contentSpacing: Dp,
    header: (@Composable Auth0BottomSheetScope.() -> Unit)?,
    footer: (@Composable Auth0BottomSheetScope.() -> Unit)?,
    content: @Composable Auth0BottomSheetScope.() -> Unit,
) {
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val focusManager = LocalFocusManager.current
    // Once a close has begun the sheet is on its way out, so a tap or a key on it would act on a screen about to go.
    LaunchedEffect(scope.isClosing) { if (scope.isClosing) focusManager.clearFocus() }
    Box {
        SheetBody(scope, screenHeight, scrollable, contentSpacing, header, footer, content)
        if (scope.isClosing) {
            Box(
                modifier = Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent().changes.forEach { it.consume() }
                    }
                },
            )
        }
    }
}

@Composable
private fun SheetBody(
    scope: Auth0BottomSheetScope,
    screenHeight: Dp,
    scrollable: Boolean,
    contentSpacing: Dp,
    header: (@Composable Auth0BottomSheetScope.() -> Unit)?,
    footer: (@Composable Auth0BottomSheetScope.() -> Unit)?,
    content: @Composable Auth0BottomSheetScope.() -> Unit,
) {
    val dimensions = Auth0Theme.dimensions
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(max = sheetMaxHeight(screenHeight)).imePadding(),
    ) {
        if (header != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = dimensions.spacingLg, end = dimensions.spacingLg),
                verticalArrangement = Arrangement.spacedBy(contentSpacing),
            ) {
                scope.header()
            }
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(
                    start = dimensions.spacingLg,
                    end = dimensions.spacingLg,
                    top = if (header != null) contentSpacing else 0.dp,
                    bottom = if (footer == null) dimensions.spacingLg else 0.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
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

/**
 * The body of the sheet: [SheetBodyLayout], with [LocalOnSheetSurface] set so the controls in it know they sit on the
 * sheet, not on the screen.
 */
@Composable
internal fun Auth0SheetBody(
    scope: Auth0BottomSheetScope,
    scrollable: Boolean,
    contentSpacing: Dp,
    header: (@Composable Auth0BottomSheetScope.() -> Unit)? = null,
    footer: (@Composable Auth0BottomSheetScope.() -> Unit)?,
    content: @Composable Auth0BottomSheetScope.() -> Unit,
) {
    CompositionLocalProvider(LocalOnSheetSurface provides true) {
        SheetBodyLayout(scope, scrollable, contentSpacing, header, footer, content)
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
     * True from the moment a close begins by [dismiss], the close button or an option, until the sheet is open again. The
     * body takes no taps and gives up the focus meanwhile, so nothing is started that the close would then drop.
     */
    val isClosing: Boolean
        get() = closeState.isClosing

    /** True while the keyboard is up. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun isImeVisible(): Boolean = WindowInsets.isImeVisible

    /**
     * The least height the content of a sheet that fits [fraction] of the screen needs to fill it, once the grabber and
     * the bottom margin are taken off. A step that wants its button at the foot of the sheet asks for it.
     */
    @Composable
    fun minContentHeight(fraction: Float): Dp {
        val dimensions = Auth0Theme.dimensions
        return contentMinHeight(
            screenHeight = LocalConfiguration.current.screenHeightDp.dp,
            fraction = fraction,
            chrome = dimensions.dragHandleHeight() + dimensions.spacingLg,
        )
    }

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

    /**
     * A round close button at the start of the sheet. While the sheet is locked it stays, dimmed, and ignores taps. With
     * an [onClick] of its own it is the host's step back inside the sheet, which the lock does not stop.
     */
    @Composable
    fun CloseButton(contentDescription: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
        val isLocked = isDismissLocked() && onClick == null
        val colors = Auth0Theme.colors
        IconButton(
            onClick = { onClick?.invoke() ?: dismiss() },
            enabled = !isLocked,
            // The button is a 48 dp target around a 40 dp circle: shifted so the circle, not the target, meets the margin.
            modifier = modifier
                .offset(x = -Auth0Theme.dimensions.spacingXxs)
                .alpha(if (isLocked) DISABLED_ALPHA else 1f),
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
     * shows a masked number, so the font draws it the same at every size. A [subtitleLine] with links or styling of its
     * own is drawn in place of [subtitle].
     */
    @Composable
    fun Header(
        title: String,
        modifier: Modifier = Modifier,
        subtitle: String? = null,
        subtitleFontFeatures: String? = null,
        subtitleLine: AnnotatedString? = null,
    ) {
        val colors = Auth0Theme.colors
        val typography = Auth0Theme.typography
        Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingXs)) {
            Text(
                text = title,
                style = typography.titleLarge.copy(fontFamily = SheetTitleFont),
                color = colors.textBold,
                modifier = Modifier.semantics { heading() },
            )
            val line = subtitleLine ?: subtitle?.takeIf { it.isNotBlank() }?.let { AnnotatedString(it) }
            if (line != null) {
                Text(
                    text = line,
                    style = typography.body.withFontFeatures(subtitleFontFeatures),
                    color = colors.textDefault,
                )
            }
        }
    }

    /**
     * The rows, with a divider between each two. A row closes the sheet, then acts; with [closesSheet] false it only
     * acts, for a sheet that changes its content, and the lock does not stop it.
     */
    @Composable
    fun Options(options: List<Auth0BottomSheetOption>, modifier: Modifier = Modifier, closesSheet: Boolean = true) {
        Column(modifier = modifier) {
            options.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider(thickness = HAIRLINE, color = sheetDividerColor())
                OptionRow(option, closesSheet)
            }
        }
    }

    @Composable
    private fun OptionRow(option: Auth0BottomSheetOption, closesSheet: Boolean) {
        val colors = Auth0Theme.colors
        val dimensions = Auth0Theme.dimensions
        val onClick by rememberUpdatedState(option.onClick)
        // A row that closes the sheet is a way out of it, so it waits with the rest while a request runs.
        val isEnabled = option.enabled && (!closesSheet || !isDismissLocked())
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .clickable(enabled = isEnabled, role = Role.Button) {
                    if (closesSheet) dismiss(then = { onClick() }) else onClick()
                }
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

/** The grabber: 36 by 4 dp, 8 dp under the top and 4 above what follows, the nearest tokens to a 35 by 5 design size. */
@Composable
internal fun Auth0DragHandle() {
    val dimensions = Auth0Theme.dimensions
    Box(
        modifier = Modifier
            .padding(top = dimensions.spacingXs, bottom = dimensions.spacingXxs)
            .size(width = dimensions.spacingXl + dimensions.spacingXxs, height = dimensions.spacingXxs)
            .clip(CircleShape)
            .background(sheetControlColors(onSheet = true)?.border ?: Auth0Theme.colors.borderDefault),
    )
}

/** What [Auth0DragHandle] takes of the sheet's height: its margins and its own height. */
private fun Auth0Dimensions.dragHandleHeight(): Dp = spacingXs + spacingXxs + spacingXxs
