package com.auth0.universalcomponents.feature.embedded.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.presentation.ui.flow.flowBackground
import com.auth0.universalcomponents.theme.Auth0Theme

private const val BACK_DISABLED_ALPHA = 0.4f

/** The top bar with the back arrow and the [title], "Log in" unless the screen says otherwise. No title when empty. */
@Composable
internal fun LoginNavigationBar(
    onBack: () -> Unit,
    title: String = stringResource(R.string.embedded_login_title),
    isBackEnabled: Boolean = true,
) {
    val colors = Auth0Theme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(Auth0Theme.dimensions.spacingXxl)
            .padding(horizontal = Auth0Theme.dimensions.spacingXxs),
    ) {
        // Back waits while a request is on its way, and says so by fading, as the rest of the screen does.
        IconButton(onClick = onBack, enabled = isBackEnabled, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.embedded_login_back),
                tint = colors.textBold.copy(alpha = if (isBackEnabled) 1f else BACK_DISABLED_ALPHA),
                modifier = Modifier.size(Auth0Theme.sizes.iconMedium),
            )
        }
        // The title fades in and out as the screen changes, and an old one stays until it has faded.
        AnimatedContent(
            targetState = title,
            modifier = Modifier.align(Alignment.Center),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "barTitle",
        ) { shown ->
            if (shown.isNotEmpty()) {
                Text(text = shown, style = Auth0Theme.typography.title, color = colors.textBold)
            }
        }
    }
}

/** The frame every login screen sits in: glowing background, navigation bar on top, content below. */
@Composable
internal fun LoginScreenFrame(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.embedded_login_title),
    isBackEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .flowBackground()
            .statusBarsPadding(),
    ) {
        LoginNavigationBar(onBack = onBack, title = title, isBackEnabled = isBackEnabled)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .navigationBarsPadding(),
        ) {
            content()
        }
    }
}
