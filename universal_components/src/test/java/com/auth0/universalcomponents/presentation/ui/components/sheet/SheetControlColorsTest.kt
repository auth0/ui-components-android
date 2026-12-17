package com.auth0.universalcomponents.presentation.ui.components.sheet

import androidx.compose.ui.graphics.luminance
import com.auth0.universalcomponents.theme.Auth0Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SheetControlColorsTest {

    @Test
    fun `dark sheet - a control is the darkest layer with an outline that shows on the sheet`() {
        val dark = Auth0Color.dark()

        val colors = sheetControlColorsFor(dark, onSheet = true)!!

        assertThat(colors.fill).isEqualTo(dark.backgroundLayerBase)
        assertThat(colors.border).isNotEqualTo(dark.backgroundLayerTop)
        assertThat(colors.border).isNotEqualTo(dark.backgroundLayerBase)
        assertThat(colors.border.alpha).isEqualTo(1f)
        assertThat(colors.focusedBorder.luminance()).isGreaterThan(colors.border.luminance())
    }

    @Test
    fun `light sheet - a control keeps the colors it always had`() {
        assertThat(sheetControlColorsFor(Auth0Color.light(), onSheet = true)).isNull()
    }

    @Test
    fun `off a sheet - nothing changes, in either mode`() {
        assertThat(sheetControlColorsFor(Auth0Color.dark(), onSheet = false)).isNull()
        assertThat(sheetControlColorsFor(Auth0Color.light(), onSheet = false)).isNull()
    }

    @Test
    fun `dark - the colors that vanished on the sheet are the ones it replaces`() {
        val dark = Auth0Color.dark()

        assertThat(dark.backgroundLayerTop).isEqualTo(dark.borderDefault)
        assertThat(dark.borderSubtle.alpha).isEqualTo(0f)
    }
}
