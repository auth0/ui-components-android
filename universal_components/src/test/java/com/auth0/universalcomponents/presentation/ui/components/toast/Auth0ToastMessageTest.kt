package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.theme.Auth0Color
import com.auth0.universalcomponents.theme.Auth0Sizes
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class Auth0ToastMessageTest {

    private val light = Auth0Color.light()
    private val dark = Auth0Color.dark()

    // region identity

    @Test
    fun `message - the same words twice - are two toasts, so the second replaces the first`() {
        val first = Auth0ToastMessage("Email verified")
        val again = Auth0ToastMessage("Email verified")

        assertThat(first).isNotEqualTo(again)
        assertThat(first.id).isNotEqualTo(again.id)
    }

    @Test
    fun `message - the same value - is itself`() {
        val toast = Auth0ToastMessage("Email verified")

        assertThat(toast).isEqualTo(toast)
        assertThat(toast.hashCode()).isEqualTo(toast.hashCode())
    }

    // endregion

    // region what it carries

    @Test
    fun `message - with only words - is the design's success toast, on the screen's edge, with no time of its own`() {
        val toast = Auth0ToastMessage("Account created")

        assertThat(toast.text).isEqualTo("Account created")
        assertThat(toast.style).isEqualTo(Auth0ToastStyle.Success)
        assertThat(toast.edge).isNull()
        assertThat(toast.duration).isNull()
    }

    @Test
    fun `message - with an icon - is the success toast with that icon`() {
        val icon = Auth0ToastIcon.Resource(R.drawable.ic_copy)

        val toast = Auth0ToastMessage("Link copied", icon = icon, duration = 2.seconds)

        assertThat(toast.style.icon).isEqualTo(icon)
        assertThat(toast.style.layout).isEqualTo(Auth0ToastStyle.Success.layout)
        assertThat(toast.duration).isEqualTo(2.seconds)
    }

    @Test
    fun `message - with no icon - is the success toast without one`() {
        val toast = Auth0ToastMessage("Copied", icon = null)

        assertThat(toast.style.icon).isNull()
        assertThat(toast.style.layout).isEqualTo(Auth0ToastStyle.Layout.Card)
    }

    @Test
    fun `message - an edge of its own - wins over the host's`() {
        val own = Auth0ToastMessage("Copied", edge = Auth0ToastEdge.Bottom)
        val none = Auth0ToastMessage("Copied")

        assertThat(own.resolvedEdge(Auth0ToastEdge.Top)).isEqualTo(Auth0ToastEdge.Bottom)
        assertThat(none.resolvedEdge(Auth0ToastEdge.Top)).isEqualTo(Auth0ToastEdge.Top)
        assertThat(none.resolvedEdge(Auth0ToastEdge.Bottom)).isEqualTo(Auth0ToastEdge.Bottom)
    }

    // endregion

    // region styles

    @Test
    fun `success - a green check on the raised surface, in the theme's colors - light and dark`() {
        val style = Auth0ToastStyle.Success

        assertThat(style.icon).isEqualTo(Auth0ToastIcon.Resource(R.drawable.ic_toast_success))
        assertThat(style.icon?.tinted).isTrue()
        assertThat(style.layout).isEqualTo(Auth0ToastStyle.Layout.Card)
        assertThat(style.iconColor(light)).isEqualTo(Color(0xFF218C4D))
        assertThat(style.background(light)).isEqualTo(light.backgroundLayerTop)
        assertThat(style.foreground(light)).isEqualTo(light.textBold)
        assertThat(style.iconColor(dark)).isEqualTo(dark.foregroundSuccess)
        assertThat(style.background(dark)).isEqualTo(dark.backgroundLayerTop)
        assertThat(style.foreground(dark)).isEqualTo(dark.textBold)
    }

    @Test
    fun `notice - a small toast in the brand's primary colors, with no icon`() {
        val style = Auth0ToastStyle.Notice

        assertThat(style.icon).isNull()
        assertThat(style.layout).isEqualTo(Auth0ToastStyle.Layout.Compact)
        assertThat(style.background(light)).isEqualTo(light.backgroundPrimary)
        assertThat(style.foreground(light)).isEqualTo(light.textOnPrimary)
        assertThat(style.background(dark)).isEqualTo(dark.backgroundPrimary)
        assertThat(style.foreground(dark)).isEqualTo(dark.textOnPrimary)
    }

    @Test
    fun `a style built with no arguments - has no icon, and the card's surface and words`() {
        val style = Auth0ToastStyle()

        assertThat(style.icon).isNull()
        assertThat(style.layout).isEqualTo(Auth0ToastStyle.Layout.Card)
        assertThat(style.background(light)).isEqualTo(light.backgroundLayerTop)
        assertThat(style.foreground(light)).isEqualTo(light.textBold)
    }

    @Test
    fun `a style copied from another - changes only what was set`() {
        val warning = Auth0ToastStyle.Success.copy(iconColor = { Color(0xFFFF9500) })

        assertThat(warning.iconColor(light)).isEqualTo(Color(0xFFFF9500))
        assertThat(warning.background(light)).isEqualTo(light.backgroundLayerTop)
        assertThat(warning.icon).isEqualTo(Auth0ToastStyle.Success.icon)
    }

    @Test
    fun `a color closure - sees the theme it is drawn in, so a custom theme and dark mode reach it`() {
        val custom = light.copy(backgroundPrimary = Color(0xFF123456))

        assertThat(Auth0ToastStyle.Notice.background(custom)).isEqualTo(Color(0xFF123456))
    }

    @Test
    fun `an icon - tinted unless it asks to keep its own colors`() {
        assertThat(Auth0ToastIcon.Resource(R.drawable.ic_copy).tinted).isTrue()
        assertThat(Auth0ToastIcon.Resource(R.drawable.ic_copy, tinted = false).tinted).isFalse()
        assertThat(Auth0ToastIcon.Vector(mockImageVector()).tinted).isTrue()
    }

    // endregion

    // region size tokens

    @Test
    fun `sizes - a toast is at least 56 high and at most 370 wide, as designed`() {
        val sizes = Auth0Sizes.default()

        assertThat(sizes.toastMinHeight).isEqualTo(56.dp)
        assertThat(sizes.toastMaxWidth).isEqualTo(370.dp)
    }

    @Test
    fun `sizes written before the toast ones - still compile, and get them`() {
        val before = Auth0Sizes(
            buttonHeight = 56.dp,
            inputHeight = 68.dp,
            otpFieldWidth = 52.dp,
            otpFieldHeight = 60.dp,
            codeContainerHeight = 56.dp,
            iconSmall = 16.dp,
            iconMedium = 24.dp,
            iconLarge = 32.dp,
            padding = 16.dp,
            paddingLarge = 24.dp,
        )

        assertThat(before.toastMinHeight).isEqualTo(56.dp)
        assertThat(before.toastMaxWidth).isEqualTo(370.dp)
    }

    // endregion

    private fun mockImageVector(): ImageVector = ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).build()
}
