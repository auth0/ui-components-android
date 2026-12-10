package com.auth0.universalcomponents.feature.embedded

/**
 * Whether passkeys are offered: "Continue with passkey" on the first screen of [EmbeddedLoginScreen], and "Create a
 * passkey" at the end of a sign-up ([EmbeddedSignupScreen], or the one the login links to). Off unless the app turns it
 * on: a passkey only works once the app is set up for it, which this library can't check.
 */
enum class EmbeddedLoginPasskey {

    /**
     * "Continue with passkey" on the first screen, and "Create a passkey" when a sign-up ends, when the tenant offers
     * them. Pass it once the app is set up: a custom domain, and the app's package name and SHA-256 fingerprints on the
     * Auth0 application. Without them every passkey fails: see "Sign in with a Passkey" in EXAMPLES.md.
     */
    Offered,

    /**
     * No passkey button, no "Create a passkey" screen, and the server isn't told the login can use one. The default: a
     * sign-up creates the account with a password or none.
     */
    Hidden,
}
