package com.auth0.universalcomponents.presentation.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.auth0.universalcomponents.presentation.ui.components.toast.Auth0ToastHost
import com.auth0.universalcomponents.presentation.ui.components.toast.Auth0ToastMessage

/**
 * Shows [message] in a snackbar.
 *
 * Replaced by [Auth0ToastHost], which shows a message the same way but with the design's timing, motion and screen
 * reader support. It is not a drop-in: build an [Auth0ToastMessage] in the event handler and pass it to the host.
 */
@Deprecated(
    message = "Use Auth0ToastHost with an Auth0ToastMessage instead.",
    level = DeprecationLevel.WARNING,
)
@Composable
public fun SnackBar(
    message: String,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val sizes = com.auth0.universalcomponents.theme.Auth0Theme.sizes

    SnackbarHost(
        hostState = snackbarHostState,
        modifier = modifier
            .padding(sizes.padding)
    )

    LaunchedEffect(message) {
        snackbarHostState.showSnackbar(message)
    }
}
