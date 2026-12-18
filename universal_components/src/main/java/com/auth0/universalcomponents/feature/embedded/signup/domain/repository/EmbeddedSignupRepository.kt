package com.auth0.universalcomponents.feature.embedded.signup.domain.repository

import com.auth0.android.embedded.authorize.PhoneDeliveryMethod
import com.auth0.android.result.Credentials
import com.auth0.universalcomponents.domain.network.EmptyResult
import com.auth0.universalcomponents.domain.network.Result
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupChallenge
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupError
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupFailure
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupIdentifier
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupOpened
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.SignupProgress
import com.auth0.universalcomponents.feature.mfachallenge.domain.repository.MfaRepository

/**
 * The only way a sign-up talks to Auth0. One instance per sign-up, because the SDK keeps a session of its own, which
 * is not the login's. Every failure comes back as a [SignupFailure] inside the [Result]; nothing is thrown but
 * cancellation.
 */
internal interface EmbeddedSignupRepository {

    /**
     * Opens a sign-up, which also starts it over, and says what it asks for and what to do first. Fails with
     * [SignupError.Unavailable] when the connection offers no sign-up this flow can finish.
     */
    suspend fun open(): Result<SignupOpened, SignupFailure>

    /**
     * Tells the server what the new account is identified by and returns the code it will send. Nothing is sent to
     * the user yet. Fails with [SignupError.CodeNotSent] when the server offers no way to send one. When the last
     * failure ended the sign-up (a code that timed out, say) it opens a new one first, so editing the number and
     * continuing works as a new sign-up would. [startsOver] opens a new one first too: a value already verified has
     * spent its code, so another one needs a sign-up of its own.
     */
    suspend fun identify(
        identifier: SignupIdentifier,
        startsOver: Boolean = false,
    ): Result<SignupChallenge, SignupFailure>

    /**
     * Sends the code [challenge] stands for, the way given: [delivery] is null for an email, which is only ever emailed,
     * and for a phone one of [SignupChallenge.deliveries]. Sending it again is the same call.
     */
    suspend fun sendCode(challenge: SignupChallenge, delivery: PhoneDeliveryMethod?): EmptyResult<SignupFailure>

    /**
     * A new code for [identifier] once the last one timed out, which ended the server's sign-up with it: opens a new
     * sign-up, identifies it again and sends the code, the way given. Returns the fresh challenge.
     */
    suspend fun replaceExpiredCode(
        identifier: SignupIdentifier,
        delivery: PhoneDeliveryMethod?,
    ): Result<SignupChallenge, SignupFailure>

    /**
     * Checks a code the user received. A wrong one fails with [SignupError.InvalidCode] and keeps the session. Fails with
     * [SignupError.SetUpRequired] when the identifier already has an account that the tenant will not sign in until it
     * has a second factor, and the answer asks for one to be set up.
     */
    suspend fun verify(code: String): Result<SignupProgress, SignupFailure>

    /**
     * Creates the account once every required identifier is verified, with [password] when the server takes one; null
     * sends none. A password the connection's policy refuses fails with [SignupError.InvalidPassword] and keeps the
     * session. Fails with [SignupError.SetUpRequired] when the tenant asks for a second factor to be set up, and with
     * [SignupError.MoreStepsRequired] when it wants anything else a sign-up doesn't give.
     */
    suspend fun createAccount(password: String? = null): Result<Credentials, SignupFailure>

    /**
     * Creates the account with the passkey the system sheet returned for the offer ([registrationJson]); a passkey
     * replaces the password, so none is sent. The server refusing it fails with [SignupError.PasskeyRejected], which
     * carries its new offer; the SDK refusing it before sending anything fails with [SignupError.PasskeyNotCreated].
     * Both keep the session. Fails with [SignupError.SetUpRequired] or [SignupError.MoreStepsRequired] as [createAccount] does.
     * A lost connection ([SignupError.Network]) is not to be sent again: the server may have used the offer's challenge,
     * and the SDK clears its session before it asks for the tokens.
     */
    suspend fun createAccountWithPasskey(registrationJson: String): Result<Credentials, SignupFailure>

    /**
     * The second factor on this sign-up's own session, for an account that [SignupError.SetUpRequired] says must set one
     * up. It is built with this repository, from the same SDK client, and so is always there.
     */
    fun mfaRepository(): MfaRepository
}
