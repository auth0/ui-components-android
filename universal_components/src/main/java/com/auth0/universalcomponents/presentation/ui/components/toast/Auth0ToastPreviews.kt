package com.auth0.universalcomponents.presentation.ui.components.toast

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.auth0.universalcomponents.theme.Auth0Theme

/** The toasts of the design, to check against it in Android Studio: light and dark, one line and two, and the notice. */
@Composable
private fun ToastGallery() {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Auth0Toast("Account created")
        Auth0Toast("Email verified")
        Auth0Toast("Phone number verified")
        Auth0Toast("Account created. You can now log in with your email or phone number.")
        Auth0Toast("Copied", style = Auth0ToastStyle.Notice)
    }
}

@Preview(name = "Toasts · light", showBackground = true, backgroundColor = 0xFFE6F7EA, widthDp = 402)
@Composable
private fun ToastGalleryLightPreview() {
    Auth0Theme(darkTheme = false) { ToastGallery() }
}

@Preview(name = "Toasts · dark", showBackground = true, backgroundColor = 0xFF18181B, widthDp = 402)
@Composable
private fun ToastGalleryDarkPreview() {
    Auth0Theme(darkTheme = true) { ToastGallery() }
}
