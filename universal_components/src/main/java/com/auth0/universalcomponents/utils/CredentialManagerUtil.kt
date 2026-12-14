package com.auth0.universalcomponents.utils

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.CreateCredentialNoCreateOptionException
import androidx.credentials.exceptions.CreateCredentialProviderConfigurationException
import androidx.credentials.exceptions.CreateCredentialUnsupportedException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.credentials.exceptions.domerrors.NotAllowedError
import androidx.credentials.exceptions.publickeycredential.GetPublicKeyCredentialDomException
import com.auth0.universalcomponents.Auth0UniversalComponents
import kotlin.coroutines.cancellation.CancellationException

suspend fun createCredential(
    context: Context,
    authParamsJson: String
): String = createCredential(context, CreatePublicKeyCredentialRequest(authParamsJson))

internal suspend fun createCredential(context: Context, request: CreatePublicKeyCredentialRequest): String {
    val credentialsManager =
        Auth0UniversalComponents.passkeyConfiguration.credentialManager ?: CredentialManager.create(context)
    val response = credentialsManager.createCredential(context, request)
    val publicKeyResponse = response as? CreatePublicKeyCredentialResponse
        ?: error("Unexpected credential response type: ${response::class.java.name}")
    return publicKeyResponse.registrationResponseJson
}

/** How the system passkey sheet ended. */
internal sealed interface PasskeySignIn {

    /** The user picked a passkey; [responseJson] is its answer to the server's challenge. */
    data class Signed(val responseJson: String) : PasskeySignIn {
        override fun toString() = "Signed(responseJson=***)"
    }

    /** The user closed the sheet. */
    data object Cancelled : PasskeySignIn

    /** The device has no passkey for this sign-in. */
    data object NoPasskey : PasskeySignIn

    /** Nothing on this device can show the sheet (no credential provider, or passkeys aren't supported), so trying again can't help. */
    data class Unavailable(val cause: Exception) : PasskeySignIn

    /** The sheet could not run, or returned something that isn't a passkey. */
    data class Failed(val cause: Exception) : PasskeySignIn
}

/**
 * Shows the system passkey sheet for the server's [requestJson]. [context] must be an Activity. Only cancelling the
 * coroutine escapes: this runs in a ViewModel's scope, where an exception nobody catches ends the app, so whatever the
 * library throws for a bad request, a missing provider or a context it can't use comes back as a [PasskeySignIn].
 */
internal suspend fun getPasskey(context: Context, requestJson: String): PasskeySignIn =
    runCatching { showPasskeySheet(context, requestJson) }.getOrElse { thrown ->
        // Cancelling the coroutine, and an Error such as running out of memory, are not a sheet that failed to run.
        if (thrown is Exception && thrown !is CancellationException) thrown.toPasskeySignIn() else throw thrown
    }

private suspend fun showPasskeySheet(context: Context, requestJson: String): PasskeySignIn {
    // Creating the manager can fail too, and a request that isn't valid JSON throws IllegalArgumentException.
    val credentialManager =
        Auth0UniversalComponents.passkeyConfiguration.credentialManager ?: CredentialManager.create(context)
    val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(requestJson)))
    val credential = credentialManager.getCredential(context, request).credential
    return if (credential is PublicKeyCredential) {
        PasskeySignIn.Signed(credential.authenticationResponseJson)
    } else {
        PasskeySignIn.Failed(IllegalStateException("Not a passkey: ${credential.type}"))
    }
}

/** What a sheet that threw means for the user. */
private fun Exception.toPasskeySignIn(): PasskeySignIn = when (this) {
    is GetCredentialCancellationException -> PasskeySignIn.Cancelled
    is NoCredentialException -> PasskeySignIn.NoPasskey
    // Some providers report a closed biometric prompt as a DOM "NotAllowedError" rather than as a cancel.
    is GetPublicKeyCredentialDomException ->
        if (domError is NotAllowedError) PasskeySignIn.Cancelled else PasskeySignIn.Failed(this)
    is GetCredentialProviderConfigurationException, is GetCredentialUnsupportedException ->
        PasskeySignIn.Unavailable(this)
    // An interrupted request, and anything else, can be tried again.
    else -> PasskeySignIn.Failed(this)
}

/** How the system sheet for creating a passkey ended. */
internal sealed interface PasskeyCreation {

    /** The user created a passkey; [registrationJson] is its answer to the server's offer. */
    data class Created(val registrationJson: String) : PasskeyCreation {
        override fun toString() = "Created(registrationJson=***)"
    }

    /**
     * The user closed the sheet, or it could not run or returned something that isn't a passkey. Trying again can help.
     * The [cause] is for the log: by its class only, as its words come from the system.
     */
    data class NotCreated(val cause: Exception) : PasskeyCreation

    /**
     * No passkey can be created, and trying again can't help: nothing on this device can create one (no credential
     * provider, or passkeys aren't supported), or the library refused to build a request from the server's offer. The
     * [cause] is for the log: by its class only, as its words come from the system.
     */
    data class Unavailable(val cause: Exception) : PasskeyCreation

    /** The screen went away with the sheet open, so it was closed with it: nothing failed, and nobody is waiting. */
    data object Cancelled : PasskeyCreation
}

/**
 * Shows the system sheet that creates a passkey for the server's [requestJson], as getPasskey does for signing in:
 * [context] must be an Activity, and only cancelling the coroutine escapes. The caller logs the cause of a failure.
 */
internal suspend fun createPasskey(context: Context, requestJson: String): PasskeyCreation {
    // Only this step says the offer itself is bad. Its words can repeat the offer, the server's challenge, so they
    // aren't kept: the class is enough to log.
    val request = runCatching { passkeyCreationRequest(requestJson) }.getOrElse { thrown ->
        if (thrown is Exception) {
            return PasskeyCreation.Unavailable(
                IllegalArgumentException("The offer couldn't be turned into a request (${thrown.javaClass.name})"),
            )
        }
        throw thrown
    }
    return runCatching { PasskeyCreation.Created(createCredential(context, request)) }.getOrElse { thrown ->
        if (thrown is Exception && thrown !is CancellationException) thrown.toPasskeyCreation() else throw thrown
    }
}

/** The library's request for the server's offer; throws for one it can't read. */
internal fun passkeyCreationRequest(requestJson: String): CreatePublicKeyCredentialRequest =
    CreatePublicKeyCredentialRequest(requestJson)

private fun Exception.toPasskeyCreation(): PasskeyCreation = when (this) {
    is CreateCredentialProviderConfigurationException,
    is CreateCredentialUnsupportedException,
    is CreateCredentialNoCreateOptionException,
    -> PasskeyCreation.Unavailable(this)
    // A closed sheet, a DOM error, an interrupted request and anything else can be tried again.
    else -> PasskeyCreation.NotCreated(this)
}
