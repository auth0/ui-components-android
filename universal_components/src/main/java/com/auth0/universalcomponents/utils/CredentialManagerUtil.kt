package com.auth0.universalcomponents.utils

import android.content.Context
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.auth0.universalcomponents.Auth0UniversalComponents

suspend fun createCredential(
    context: Context,
    authParamsJson: String
): String {
    val credentialsManager =
        Auth0UniversalComponents.passkeyConfiguration.credentialManager ?: CredentialManager.create(context)
    val request = CreatePublicKeyCredentialRequest(authParamsJson)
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

    /** The sheet could not run, or returned something that isn't a passkey. */
    data class Failed(val cause: Exception) : PasskeySignIn
}

/** Shows the system passkey sheet for the server's [requestJson]. [context] must be, or wrap, an Activity. */
internal suspend fun getPasskey(context: Context, requestJson: String): PasskeySignIn {
    val credentialManager =
        Auth0UniversalComponents.passkeyConfiguration.credentialManager ?: CredentialManager.create(context)
    return try {
        // Inside the try: a request that isn't valid JSON throws IllegalArgumentException.
        val request = GetCredentialRequest(listOf(GetPublicKeyCredentialOption(requestJson)))
        val credential = credentialManager.getCredential(context, request).credential
        if (credential is PublicKeyCredential) {
            PasskeySignIn.Signed(credential.authenticationResponseJson)
        } else {
            PasskeySignIn.Failed(IllegalStateException("Not a passkey: ${credential.type}"))
        }
    } catch (expected: GetCredentialCancellationException) {
        PasskeySignIn.Cancelled
    } catch (expected: NoCredentialException) {
        PasskeySignIn.NoPasskey
    } catch (e: GetCredentialException) {
        PasskeySignIn.Failed(e)
    } catch (e: IllegalArgumentException) {
        PasskeySignIn.Failed(e)
    }
}
