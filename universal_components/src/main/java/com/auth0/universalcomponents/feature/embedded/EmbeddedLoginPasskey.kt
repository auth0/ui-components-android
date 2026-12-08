package com.auth0.universalcomponents.feature.embedded

/**
 * Whether the first screen of [EmbeddedLoginScreen] offers to sign in with a passkey. Off unless the app turns it on:
 * a passkey only works once the app is set up for it, which this library can't check.
 */
enum class EmbeddedLoginPasskey {

    /**
     * "Continue with passkey" on the first screen, when the tenant offers it. Pass it once the app is set up: a custom
     * domain, and the app's package name and SHA-256 fingerprints on the Auth0 application. Without them every passkey
     * fails: see "Sign in with a Passkey" in EXAMPLES.md.
     */
    Offered,

    /** No passkey button, and the server isn't told the login can use one. The default. */
    Hidden,
}
