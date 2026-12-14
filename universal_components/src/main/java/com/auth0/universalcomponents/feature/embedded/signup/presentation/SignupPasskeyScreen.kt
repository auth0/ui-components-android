package com.auth0.universalcomponents.feature.embedded.signup.presentation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInlineError
import com.auth0.universalcomponents.presentation.ui.flow.FlowLinkButton
import com.auth0.universalcomponents.presentation.ui.flow.FlowPrimaryButton
import com.auth0.universalcomponents.presentation.ui.flow.FlowScreenHeader
import com.auth0.universalcomponents.presentation.ui.flow.FlowStepLayout
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * The last step of a sign-up whose server offers a passkey: what a passkey gives the user, for the account of
 * [account] (the email or phone number as typed). "Create a passkey" ([onCreatePasskey]) opens the system sheet, and
 * "Continue without a passkey" ([onContinueWithout]) creates the account with no credential. A null [onContinueWithout]
 * leaves that action out, for a passkey that can't be skipped.
 *
 * [errorMessage] says why the last try failed, above the button, which then reads "Try again". It hides while a request
 * is on its way. With no offer left ([canCreate] is false) only "Continue without a passkey" remains; a passkey that
 * is required and has no offer left ends the sign-up before this screen is shown. [isCreating] spins "Create a
 * passkey" and [isContinuingWithout] spins the skip; either turns both off.
 */
@Composable
internal fun SignupPasskeyScreen(
    account: String,
    onCreatePasskey: () -> Unit,
    onContinueWithout: (() -> Unit)?,
    modifier: Modifier = Modifier,
    canCreate: Boolean = true,
    isCreating: Boolean = false,
    isContinuingWithout: Boolean = false,
    errorMessage: String? = null,
) {
    val isBusy = isCreating || isContinuingWithout

    FlowStepLayout(
        modifier = modifier,
        pageDescription = {
            FlowScreenHeader(
                title = stringResource(R.string.embedded_signup_passkey_title),
                subtitle = account.takeIf { it.isNotBlank() }
                    ?.let { stringResource(R.string.embedded_signup_passkey_subtitle, it) },
            )
        },
        content = {
            PasskeyBenefits()
            Spacer(Modifier.height(Auth0Theme.dimensions.spacingXl))
            if (errorMessage != null && !isBusy) LoginInlineError(errorMessage)
        },
        primaryAction = {
            if (canCreate) {
                FlowPrimaryButton(
                    title = stringResource(
                        if (errorMessage != null) R.string.try_again else R.string.embedded_signup_passkey_create_action,
                    ),
                    onClick = onCreatePasskey,
                    isLoading = isCreating,
                    enabled = !isBusy,
                    icon = R.drawable.ic_passkey,
                )
            } else if (onContinueWithout != null) {
                ContinueWithoutAction(onContinueWithout, isBusy, isContinuingWithout)
            }
        },
        secondaryAction = if (canCreate && onContinueWithout != null) {
            { ContinueWithoutAction(onContinueWithout, isBusy, isContinuingWithout) }
        } else {
            null
        },
        // Right under the benefits, as on the password screen.
        pinActionsToBottom = false,
        // The skip button is as tall as the main one, so its words already sit well below it.
        secondaryActionSpacing = Auth0Theme.dimensions.spacingXs,
    )
}

/** "Continue without a passkey": off while a request is on its way, and spinning when it is the one sent. */
@Composable
private fun ContinueWithoutAction(onClick: () -> Unit, isBusy: Boolean, isLoading: Boolean) {
    FlowLinkButton(
        title = stringResource(R.string.embedded_signup_passkey_continue_without),
        onClick = onClick,
        enabled = !isBusy,
        isLoading = isLoading,
        onClickLabel = stringResource(R.string.embedded_signup_passkey_continue_without_action),
    )
}

/** The three things a passkey gives the user, each an icon with a title and a line under it. */
@Composable
private fun PasskeyBenefits() {
    Column(verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingMd)) {
        PasskeyBenefit(
            icon = R.drawable.uc_passkey_fingerprint,
            title = R.string.embedded_signup_passkey_benefit_password_title,
            detail = R.string.embedded_signup_passkey_benefit_password_detail,
        )
        PasskeyBenefit(
            icon = R.drawable.uc_passkey_devices,
            title = R.string.embedded_signup_passkey_benefit_devices_title,
            detail = R.string.embedded_signup_passkey_benefit_devices_detail,
        )
        PasskeyBenefit(
            icon = R.drawable.uc_passkey_shield,
            title = R.string.embedded_signup_passkey_benefit_phishing_title,
            detail = R.string.embedded_signup_passkey_benefit_phishing_detail,
        )
    }
}

/** One benefit, said by a screen reader as its title then its line. */
@Composable
private fun PasskeyBenefit(@DrawableRes icon: Int, @StringRes title: Int, @StringRes detail: Int) {
    val dimensions = Auth0Theme.dimensions
    val colors = Auth0Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(dimensions.spacingMd),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Box(modifier = Modifier.size(Auth0Theme.sizes.iconLarge), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = colors.textBold,
                modifier = Modifier.size(Auth0Theme.sizes.iconMedium),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(dimensions.spacingXxs)) {
            Text(text = stringResource(title), style = Auth0Theme.typography.label, color = colors.textBold)
            Text(text = stringResource(detail), style = Auth0Theme.typography.bodySmall, color = colors.textDefault)
        }
    }
}
