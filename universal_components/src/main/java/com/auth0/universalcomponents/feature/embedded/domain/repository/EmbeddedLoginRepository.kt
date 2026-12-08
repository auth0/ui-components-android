package com.auth0.universalcomponents.feature.embedded.domain.repository

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.embedded.domain.model.CodeSent
import com.auth0.universalcomponents.feature.embedded.domain.model.EmbeddedLoginError
import com.auth0.universalcomponents.feature.embedded.domain.model.LoginFailure
import com.auth0.universalcomponents.feature.embedded.domain.model.LoginOption
import com.auth0.universalcomponents.feature.embedded.domain.model.PhoneCodeChoice

/**
 * The only way the flow talks to Auth0. One instance per login flow, because the SDK keeps state.
 * Every failure comes back as a [LoginFailure] inside the [Result]; nothing is thrown but cancellation.
 */
internal interface EmbeddedLoginRepository {

    /** Opens a login session and returns the sign-in methods the server offers. */
    suspend fun discover(): Result<List<LoginOption>, LoginFailure>

    /**
     * Tells the server who is signing in, an email address, an E.164 phone number or a username as [method] says, and
     * returns what it offers next: [LoginOption.EmailOtp] or [LoginOption.PhoneOtp] when a code can be sent to this
     * identifier, and [LoginOption.Password]. Nothing is sent to the user. The first one is what leads: the server's
     * order, unless the app chose which of a code and a password goes first. A username with no password step fails
     * with [EmbeddedLoginError.InvalidPassword], the same as a wrong password.
     */
    suspend fun identify(method: LoginOption, identifier: String): Result<List<LoginOption>, LoginFailure>

    /**
     * How the phone number [identify] just told the server about can be sent its code, as the server lists it; null for
     * an email or a username, and for a number the server offers no way to send one to. Nothing is sent.
     */
    suspend fun phoneCodeChoice(): PhoneCodeChoice?

    /**
     * Sends a code to [identifier], an email address or an E.164 phone number as [method] says. Straight after
     * [identify] it goes on the same session; a resend, an edited identifier or a code after a wrong password opens a
     * new one first. A phone gets it by [delivery], the way the user chose; null is the first way the server lists. An email
     * ignores it.
     *
     * Returns where the code went and how ([CodeSent]).
     */
    suspend fun startOtp(
        method: LoginOption,
        identifier: String,
        delivery: PhoneDeliveryMethod?,
    ): Result<CodeSent, LoginFailure>

    /**
     * Verifies a code the user received. A correct code signs in, or fails with [EmbeddedLoginError.MfaRequired]
     * when the server wants more, even if none of the factors it offers can be used here: MFA tells the user.
     * Fails with [EmbeddedLoginError.CodeNoLongerValid], without asking the server, once it has ended the sign-in.
     */
    suspend fun verifyOtp(code: String): Result<Credentials, LoginFailure>

    /**
     * Verifies the [password] of [identifier], typed as [method]. It goes on the session [identify] opened; when
     * that has ended (a rate limit, a breach, a timeout) a new one is opened for the same person first. A correct
     * password signs in or hands over to MFA, as [verifyOtp]; a wrong one fails with
     * [EmbeddedLoginError.InvalidPassword] and keeps the session.
     */
    suspend fun verifyPassword(
        method: LoginOption,
        identifier: String,
        password: String,
    ): Result<Credentials, LoginFailure>

    /**
     * The passkey request JSON for the system sheet: the challenge the server offers now, else one from a new sign-in.
     * Fails with [EmbeddedLoginError.PasskeyNotOffered] when the new sign-in offers no passkey. A challenge not answered
     * (the sheet was closed) is offered again, and the sign-in stays open for the next identifier typed.
     */
    suspend fun passkeyRequest(): Result<String, LoginFailure>

    /**
     * Signs in with the passkey JSON the system sheet returned. Hands over to MFA like [verifyOtp]; a rejected passkey
     * fails with [EmbeddedLoginError.PasskeyFailed].
     */
    suspend fun verifyPasskey(responseJson: String): Result<Credentials, LoginFailure>
}
