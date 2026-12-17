package com.auth0.universalcomponents.feature.embedded

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.di.UniversalComponentsModule
import com.auth0.universalcomponents.feature.embedded.presentation.LocalEmbeddedEntry
import com.auth0.universalcomponents.feature.embedded.signup.presentation.SignupHost
import com.auth0.universalcomponents.feature.embedded.signup.presentation.SignupViewModel
import com.auth0.universalcomponents.feature.mfachallenge.MfaConfiguration
import com.auth0.universalcomponents.theme.Auth0Theme
import com.auth0.universalcomponents.theme.Auth0ThemeConfiguration

/**
 * Embedded sign-up on its own: the user enters their email, their phone number, or both on one form, confirms each with a
 * one-time code, and creates the account. The server decides what it asks for, which of them are required, and in what
 * order; a connection that needs something this screen can't ask for yet, such as a username, shows "Sign-up isn't
 * available". The same goes for a connection that requires a passkey, unless [passkey] is turned on. To offer sign-up
 * from the login instead, leave `signup` at its default in [EmbeddedLoginScreen].
 *
 * The library stores nothing. When the account is created, the credentials go to [onAuthenticated], once, and keeping
 * them is the app's job. If the server signs the user in instead, because the account already exists,
 * [onAuthenticated] is called the same way. [onExit] is called when the user leaves: Back from the entry or the form, or
 * from the loading, error or success screen, or "Go back" when sign-up isn't available. Back from a code screen, or
 * from a phone's choice of how to get the code, returns to the entry instead (the form, with a verified identifier
 * read-only, when it asks for several), and Back waits while a request is running. Leaving ends the sign-up, verified
 * identifiers included: the next one starts again.
 *
 * It looks as the login does, for the same [themeConfiguration] and [entry].
 *
 * [passkey] chooses whether the account can be created with a passkey when the tenant offers one:
 * [EmbeddedLoginPasskey.Hidden] by default, which creates it with a password or none. With
 * [EmbeddedLoginPasskey.Offered], a "Create a passkey" screen follows the last code (or the password screen, when the
 * user skips the password), and "Continue without a passkey" creates the account with neither. A connection that
 * requires a passkey shows "Sign-up isn't available" unless it is turned on. Turn it on once the app is set up for
 * passkeys. Changing it starts the sign-up again.
 *
 * [mfa] customizes the second-factor set-up that follows when the tenant asks a new account for one (a phone, then the
 * recovery code to save): the words and the screens. It is the same [MfaConfiguration] as the login's, but a headless one is
 * drawn as the standard screens here, since this screen has no way to hand a set-up to the app.
 *
 * [onAccountCreated] lets the app say an account was created on its next screen, for example with an
 * "Account created" toast (`Auth0ToastHost`). It is called on the main thread, once, right after [onAuthenticated]
 * returned with the credentials of an account the user just created, by every way one is created. It is not called
 * when the server signed an existing user in instead, or when [onAuthenticated] throws. The default tells the app
 * nothing. It is the last parameter, so a lambda written after the closing parenthesis is this one.
 */
@Composable
fun EmbeddedSignupScreen(
    connection: String,
    onAuthenticated: (Credentials) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    themeConfiguration: Auth0ThemeConfiguration = Auth0ThemeConfiguration.Default,
    entry: EmbeddedEntryConfiguration = EmbeddedEntryConfiguration.Default,
    passkey: EmbeddedLoginPasskey = EmbeddedLoginPasskey.Hidden,
    mfa: MfaConfiguration = MfaConfiguration(),
    onAccountCreated: () -> Unit = {},
) {
    Auth0Theme(configuration = themeConfiguration) {
        val viewModel: SignupViewModel = viewModel(
            key = "embedded-signup:$connection:$passkey",
            factory = remember(connection, passkey) {
                UniversalComponentsModule.provideSignupViewModelFactory(
                    connection,
                    offersPasskey = passkey == EmbeddedLoginPasskey.Offered,
                )
            },
        )
        CompositionLocalProvider(LocalEmbeddedEntry provides entry) {
            SignupHost(
                viewModel = viewModel,
                onAuthenticated = onAuthenticated,
                onExit = onExit,
                modifier = modifier,
                onAccountCreated = onAccountCreated,
                mfa = mfa,
            )
        }
    }
}
