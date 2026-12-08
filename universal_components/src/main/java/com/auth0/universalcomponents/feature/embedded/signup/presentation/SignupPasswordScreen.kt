package com.auth0.universalcomponents.feature.embedded.signup.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import com.auth0.android.embedded.authorize.SignupPasswordComplexity.CharacterType
import com.auth0.universalcomponents.R
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginFieldLabel
import com.auth0.universalcomponents.feature.embedded.presentation.components.LoginInlineError
import com.auth0.universalcomponents.feature.embedded.presentation.components.PasswordField
import com.auth0.universalcomponents.feature.embedded.presentation.components.rememberDismissibleError
import com.auth0.universalcomponents.presentation.ui.flow.FlowPrimaryButton
import com.auth0.universalcomponents.presentation.ui.flow.FlowScreenHeader
import com.auth0.universalcomponents.presentation.ui.flow.FlowStepLayout
import com.auth0.universalcomponents.presentation.ui.flow.FlowTextButton
import com.auth0.universalcomponents.theme.Auth0Theme

/**
 * The last step of a sign-up whose server takes a password: the password for the account of [account] (the email or
 * phone number as typed), under [rules], each ticked as the typed [password] meets it. [password] is held by the caller
 * ([onPasswordChange]) so a rotation keeps it, and never saved; [onCreateAccount] receives it exactly as typed, once
 * every rule is met (with no rules, once it isn't empty). A password the server refused stays in the field with
 * [errorMessage] under it, which hides once the user types again. When a password is not [isRequired], "Continue without
 * password" ([onContinueWithout]) creates the account without one. [isCreating] spins Create account and
 * [isContinuingWithout] spins "Continue without password"; either turns both off.
 */
@Composable
internal fun SignupPasswordScreen(
    account: String,
    rules: List<PasswordRule>,
    isRequired: Boolean,
    password: String,
    onPasswordChange: (String) -> Unit,
    onCreateAccount: (String) -> Unit,
    onContinueWithout: () -> Unit,
    modifier: Modifier = Modifier,
    isCreating: Boolean = false,
    isContinuingWithout: Boolean = false,
    errorMessage: String? = null,
) {
    val serverError = rememberDismissibleError(errorMessage)
    val activeError = serverError.message
    val isBusy = isCreating || isContinuingWithout
    // Each rule checked once per key, for its row and for Create account.
    val met = remember(password, rules) { rules.map { it.isMetBy(password) } }
    val allMet = password.isNotEmpty() && met.all { it }
    val canCreate = !isBusy && allMet
    val submit = {
        // Done on the keyboard bypasses the button's guards.
        if (canCreate) onCreateAccount(password)
    }
    val name = stringResource(R.string.embedded_login_password_label)
    // Said on the field, so a screen reader hears whether it is required once, wherever it lands.
    val spokenName = stringResource(
        if (isRequired) {
            R.string.embedded_signup_field_required_description
        } else {
            R.string.embedded_signup_field_optional_description
        },
        name,
    )

    FlowStepLayout(
        modifier = modifier,
        pageDescription = {
            FlowScreenHeader(
                title = stringResource(R.string.embedded_signup_password_title),
                subtitle = account.takeIf { it.isNotBlank() }
                    ?.let { stringResource(R.string.embedded_signup_password_subtitle, it) },
            )
        },
        content = {
            LoginFieldLabel(
                text = stringResource(
                    if (isRequired) R.string.embedded_signup_field_required else R.string.embedded_signup_field_optional,
                    name,
                ),
                modifier = Modifier.clearAndSetSemantics {},
            )
            PasswordField(
                password = password,
                onPasswordChange = {
                    onPasswordChange(it)
                    serverError.dismiss()
                },
                contentDescription = spokenName,
                onDone = { submit() },
                isBusy = isBusy,
                isInvalid = activeError != null,
                placeholder = stringResource(R.string.embedded_signup_password_placeholder),
            )
            activeError?.let { LoginInlineError(it) }
            if (rules.isNotEmpty()) {
                Spacer(Modifier.height(Auth0Theme.dimensions.spacingLg))
                PasswordRuleList(rules = rules, met = met, allMet = allMet)
            }
        },
        primaryAction = {
            FlowPrimaryButton(
                title = stringResource(R.string.embedded_signup_create_account),
                onClick = { submit() },
                isLoading = isCreating,
                enabled = canCreate,
                clearsFocus = false,
            )
        },
        secondaryAction = if (!isRequired) {
            {
                FlowTextButton(
                    title = stringResource(R.string.embedded_signup_continue_without_password),
                    onClick = onContinueWithout,
                    enabled = !isBusy,
                    style = Auth0Theme.typography.label.copy(textDecoration = TextDecoration.Underline),
                    isLoading = isContinuingWithout,
                    onClickLabel = stringResource(R.string.embedded_signup_continue_without_password_action),
                    color = Auth0Theme.colors.foregroundLinkPrimary,
                )
            }
        } else {
            null
        },
        // Right under the rules, so the button stays in sight above the keyboard.
        pinActionsToBottom = false,
    )
}

/**
 * "Your password must contain", a heading, then one row per rule, ticked once it is [met]. A screen reader
 * hears "All requirements met" once, as the last one is met ([allMet]), rather than a word on every key. The words sit
 * on the list itself: a node with no size never reaches the screen reader.
 */
@Composable
private fun PasswordRuleList(rules: List<PasswordRule>, met: List<Boolean>, allMet: Boolean) {
    Text(
        text = stringResource(R.string.embedded_signup_password_rules_title),
        style = Auth0Theme.typography.label,
        color = Auth0Theme.colors.textBold,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(Auth0Theme.dimensions.spacingXs))
    val metText = stringResource(R.string.embedded_signup_password_rules_met).takeIf { allMet }
    Column(
        verticalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingXxs),
        modifier = Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            metText?.let { contentDescription = it }
        },
    ) {
        rules.forEachIndexed { i, rule -> PasswordRuleRow(text = rule.text(), isMet = met[i]) }
    }
}

/** A screen reader says the rule, then whether it is met. */
@Composable
private fun PasswordRuleRow(text: String, isMet: Boolean) {
    val colors = Auth0Theme.colors
    val state = stringResource(
        if (isMet) R.string.embedded_signup_password_rule_met else R.string.embedded_signup_password_rule_not_met,
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Auth0Theme.dimensions.spacingXs),
        modifier = Modifier.semantics(mergeDescendants = true) { stateDescription = state },
    ) {
        Icon(
            imageVector = if (isMet) Icons.Outlined.CheckCircle else Icons.Outlined.Circle,
            contentDescription = null,
            tint = if (isMet) colors.foregroundSuccess else colors.textDisabled,
            modifier = Modifier.size(Auth0Theme.sizes.iconSmall),
        )
        Text(
            text = text,
            style = Auth0Theme.typography.bodySmall,
            color = if (isMet) colors.textBold else colors.textDefault,
        )
    }
}

@Composable
private fun PasswordRule.text(): String = when (this) {
    is PasswordRule.MinLength ->
        pluralStringResource(R.plurals.embedded_signup_password_rule_min_length, length, length)
    is PasswordRule.Contains -> stringResource(
        when (type) {
            CharacterType.LOWERCASE -> R.string.embedded_signup_password_rule_lowercase
            CharacterType.UPPERCASE -> R.string.embedded_signup_password_rule_uppercase
            CharacterType.NUMBER -> R.string.embedded_signup_password_rule_number
            CharacterType.SPECIAL -> R.string.embedded_signup_password_rule_special
        },
    )
}
