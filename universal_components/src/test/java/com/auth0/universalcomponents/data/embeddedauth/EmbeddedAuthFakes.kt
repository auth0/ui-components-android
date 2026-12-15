package com.auth0.universalcomponents.data.embeddedauth

import com.auth0.android.callback.Callback
import com.auth0.android.embedded.EmbeddedAuthError
import com.auth0.android.embedded.EmbeddedAuthError.InsufficientAuthorization.Reason
import com.auth0.android.embedded.EmbeddedAuthException
import com.auth0.android.embedded.authorize.CredentialRequirement
import com.auth0.android.embedded.authorize.NextAction
import com.auth0.android.embedded.authorize.SignupIdentifier
import com.auth0.android.embedded.authorize.SignupPassword
import com.auth0.android.embedded.authorize.SignupPasswordComplexity
import com.auth0.android.embedded.authorize.SignupPasswordComplexity.CharacterType
import com.auth0.android.embedded.passkey.PasskeyCreationOptions
import com.auth0.android.embedded.passkey.PasskeyRequestOptions
import com.auth0.android.embedded.passkey.ResidentKey
import com.auth0.android.embedded.passkey.SignupPasskey
import com.auth0.android.embedded.passkey.UserVerification
import com.auth0.android.request.Request
import com.auth0.universalcomponents.data.FakeRequestImpl
import com.auth0.universalcomponents.feature.embedded.signup.domain.model.PasswordPolicy
import kotlinx.coroutines.CompletableDeferred

/** ES256 in COSE numbering, the key every passkey offer is expected to list. */
internal const val ES256 = -7

/** RS256 in COSE numbering: a key the server may list, though the sign-up only creates ES256 ones. */
internal const val RS256 = -257

/** A step that answers "not finished yet, do one of [next]", the way every step before the last does. */
internal fun <T> step(vararg next: NextAction, reason: Reason = Reason.NONE): Request<T, EmbeddedAuthException> =
    failingWith(
        EmbeddedAuthError.InsufficientAuthorization(next.toList(), reason),
        code = "insufficient_authorization",
    )

/** The push check a challenge asks for, due in [pollInMs]. Its QR code ([NextAction.VerifyOob.uri]) is only for enrollment. */
internal fun verifyOob(pollInMs: Int): NextAction.VerifyOob =
    sdkInstance(Int::class.java to pollInMs, String::class.java to null)

internal fun <T> failingWith(
    error: EmbeddedAuthError,
    code: String = "access_denied",
    description: String = "",
    statusCode: Int = 0,
): Request<T, EmbeddedAuthException> = FakeRequestImpl(exception = sdkException(error, code, description, statusCode))

internal fun sdkException(
    error: EmbeddedAuthError,
    code: String = "access_denied",
    description: String = "",
    statusCode: Int = 0,
): EmbeddedAuthException = sdkInstance(
    String::class.java to code,
    String::class.java to description,
    Int::class.java to statusCode,
    EmbeddedAuthError::class.java to error,
    String::class.java to null,
    String::class.java to null,
    String::class.java to null,
    Throwable::class.java to null,
)

/**
 * A step held "in flight" until the test [answer]s or [fail]s it. [finished] tells a step that got its answer apart
 * from one that was cut off while waiting.
 */
internal class InFlightRequest<T> : Request<T, EmbeddedAuthException> {

    private val outcome = CompletableDeferred<T>()

    var finished = false
        private set

    fun answer(value: T) = outcome.complete(value)

    fun fail(exception: EmbeddedAuthException) = outcome.completeExceptionally(exception)

    override suspend fun await(): T = try {
        outcome.await()
    } finally {
        finished = outcome.isCompleted
    }

    override fun execute(): T = error("Only await() is used")

    override fun start(callback: Callback<T, EmbeddedAuthException>) = error("Only await() is used")

    override fun addHeader(name: String, value: String): Request<T, EmbeddedAuthException> = this

    override fun addParameter(name: String, value: String): Request<T, EmbeddedAuthException> = this

    override fun addParameter(name: String, value: Any): Request<T, EmbeddedAuthException> = this

    override fun addParameters(parameters: Map<String, String>): Request<T, EmbeddedAuthException> = this
}

/** The SDK's constructors are internal to Kotlin but public on the JVM, so tests build real instances. */
internal inline fun <reified T> sdkInstance(vararg args: Pair<Class<*>, Any?>): T =
    T::class.java.getConstructor(*args.map { it.first }.toTypedArray())
        .newInstance(*args.map { it.second }.toTypedArray())

/** The server's sign-up offer for [identifiers], with [password] as it collects one, and the [passkey] it asks for. */
internal fun signupOffer(
    identifiers: List<SignupIdentifier> = emptyList(),
    password: CredentialRequirement = CredentialRequirement.NONE,
    passkey: CredentialRequirement = CredentialRequirement.NONE,
): NextAction.Signup = sdkInstance(
    List::class.java to identifiers,
    CredentialRequirement::class.java to password,
    CredentialRequirement::class.java to passkey,
)

/** The step that creates the account, taking [password] when given, and no passkey to choose. */
internal fun confirmSignup(password: SignupPassword? = null): NextAction.ConfirmSignup =
    sdkInstance(SignupPassword::class.java to password, SignupPasskey::class.java to null)

/** A password the server takes with the account: at least [minLength] characters, with one of each of [types]. */
internal fun signupPassword(
    required: Boolean = true,
    minLength: Int = 8,
    types: List<CharacterType> = listOf(CharacterType.LOWERCASE, CharacterType.NUMBER),
): SignupPassword = sdkInstance(
    Boolean::class.java to required,
    SignupPasswordComplexity::class.java to sdkInstance<SignupPasswordComplexity>(
        Int::class.java to minLength,
        List::class.java to types,
    ),
)

/**
 * The step that creates the account, when the connection also offers to create a passkey, as the SDK reads it:
 * [requestJson] is what the server sends for the system sheet, signed with any of the COSE [algorithms]. [password]
 * is the password it takes instead, if any.
 */
internal fun confirmSignupOfferingPasskey(
    requestJson: String = "{}",
    algorithms: List<Int> = listOf(ES256),
    password: SignupPassword? = null,
): NextAction.ConfirmSignup = sdkInstance(
    SignupPassword::class.java to password,
    SignupPasskey::class.java to sdkInstance<SignupPasskey>(
        PasskeyCreationOptions::class.java to sdkInstance<PasskeyCreationOptions>(
            String::class.java to "challenge",
            Long::class.java to 60_000L,
            PasskeyCreationOptions.RelyingParty::class.java to
                sdkInstance<PasskeyCreationOptions.RelyingParty>(
                    String::class.java to "example.com",
                    String::class.java to "Example",
                ),
            PasskeyCreationOptions.PasskeyUser::class.java to
                sdkInstance<PasskeyCreationOptions.PasskeyUser>(
                    String::class.java to "id",
                    String::class.java to "jane@example.com",
                    String::class.java to "Jane",
                ),
            List::class.java to algorithms.map {
                sdkInstance<PasskeyCreationOptions.PublicKeyCredentialParameter>(
                    String::class.java to "public-key",
                    Int::class.java to it,
                )
            },
            PasskeyCreationOptions.AuthenticatorSelection::class.java to
                sdkInstance<PasskeyCreationOptions.AuthenticatorSelection>(
                    ResidentKey::class.java to null,
                    UserVerification::class.java to null,
                ),
        ),
        String::class.java to requestJson,
    ),
)

/** The server's offer to sign in with a passkey; [requestJson] is what it sends for the system sheet. */
internal fun passkeyOffer(requestJson: String = "{}"): NextAction.VerifyPasskey = sdkInstance(
    PasskeyRequestOptions::class.java to sdkInstance<PasskeyRequestOptions>(
        String::class.java to "challenge",
        Long::class.java to 60_000L,
        String::class.java to "example.com",
        UserVerification::class.java to UserVerification.REQUIRED,
        List::class.java to emptyList<String>(),
        List::class.java to emptyList<Map<String, Any>>(),
    ),
    String::class.java to requestJson,
)

/** A password the sign-up takes: at least [minLength] characters, with one of each of [types]. */
internal fun passwordPolicy(
    required: Boolean = true,
    minLength: Int = 8,
    types: List<CharacterType> = listOf(CharacterType.LOWERCASE, CharacterType.NUMBER),
): PasswordPolicy = PasswordPolicy(isRequired = required, minLength = minLength, characterTypes = types)
