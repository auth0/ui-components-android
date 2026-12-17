package com.auth0.universalcomponents.presentation.ui.components.sheet

import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class Auth0BottomSheetHeightsTest {

    @Test
    fun `the sheet takes at most 87 and a half percent of the screen`() {
        assertThat(sheetMaxHeight(800.dp).value).isWithin(EPSILON).of(700f)
    }

    @Test
    fun `content fills the fraction of the screen that is left once the chrome is taken off`() {
        assertThat(contentMinHeight(800.dp, fraction = 0.5f, chrome = 40.dp).value).isWithin(EPSILON).of(360f)
    }

    @Test
    fun `the chrome never makes the content height negative`() {
        assertThat(contentMinHeight(100.dp, fraction = 0.1f, chrome = 40.dp)).isEqualTo(0.dp)
    }

    private companion object {
        const val EPSILON = 0.001f
    }
}
