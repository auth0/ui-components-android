package com.auth0.universalcomponents.presentation.ui

import com.auth0.universalcomponents.domain.error.Auth0Error

data class UiError(val error: Auth0Error, val onRetry: () -> Unit)

/**
 * True while `ErrorHandler` runs the browser step-up for this error. Reloading the screen then would cancel the step-up
 * before it saves its token, and send the user to the browser again.
 */
internal val UiError.waitsForStepUp: Boolean
    get() = error is Auth0Error.MfaRequired
