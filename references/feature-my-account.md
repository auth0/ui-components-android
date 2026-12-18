# My Account guide

Read when you work on My Account (the older code at the package root: `domain/`, `data/`, `presentation/`, `di/`, `token/`), `initialize` or the `TokenProvider`.

**Initialization.** The app calls this once, before any screen:

```kotlin
Auth0UniversalComponents.initialize(
    context = context,                 // the application context is kept
    account = auth0,                   // com.auth0.android.Auth0
    tokenProvider = DefaultTokenProvider(credentialsManager), // or the app's own TokenProvider
    scheme = "demo",                   // Universal Login callback scheme (step-up)
    passkeyConfiguration = PasskeyConfiguration(credentialManager, connection, userIdentity),
)
```

- A second call is ignored.
- Reading any of its values before `initialize` throws `IllegalStateException("Auth0UniversalComponents must be initialized first.")`. So does composing `AuthenticatorSettingsComponent`, or opening an embedded screen. Previews and tests never call `initialize`; tests stub the object (`TST-4`).
- An app that uses only the embedded screens still passes a `tokenProvider` and a `scheme`; they go unused.
- `PasskeyConfiguration.credentialManager` serves every passkey sheet (embedded login and sign-up too). `connection` and `userIdentity` are only for My Account passkey enrollment.
- This section is the written contract of `initialize` and `TokenProvider`. Put these facts in their KDoc when you touch them (`API-9`).
- Apps also set the manifest placeholders `auth0Domain` and `auth0Scheme` (README "Setup for Authentication"). The library's own `build.gradle` sets placeholder values for its own build; don't remove them.

**`TokenProvider`** (`token/TokenProvider.kt`):

```kotlin
interface TokenProvider {
    suspend fun fetchCredentials(): Credentials                                         // the user-info read (UserRepositoryImpl)
    suspend fun fetchApiCredentials(audience: String, scope: String? = null): APICredentials // when TokenManager has no unexpired token
    suspend fun saveApiCredentials(audience: String, credentials: APICredentials)       // not called by the library today
}
```

- The app's provider owns refresh and storage. The library never hard-codes or persists a token; `TokenManager` keeps them in memory only (`SEC-8`).
- EXAMPLES.md "CustomTokenProvider" shows an app's own provider.

**`TokenManager`:**

- A process-wide singleton, caching API credentials by `"$audience|$scope"` and also by each single scope of a multi-scope request.
- A cached token is used while `expiresAt` is in the future; there is no leeway.
- The audience is `https://<domain>/me/`.

**Scopes.** Each is a constant in its use case (and in `PasskeyViewModel`, which calls the repository directly), passed to the repository:

| Call | Scope |
|---|---|
| List factors | `read:me:factors` |
| List authentication methods | `read:me:authentication_methods` |
| Delete a method | `delete:me:authentication_methods` |
| Enroll, verify, and enroll a passkey | `create:me:authentication_methods` |

**Flow:**

- `AuthenticatorSettingsComponent(modifier, themeConfiguration)` hosts a NavHost: `AuthenticatorMethodList` → `EnrolledAuthenticatorMethod` / `EnrollAuthenticatorMethod` → `OTPVerification`.
- ViewModels: `AuthenticatorMethodsViewModel`, `EnrolledAuthenticatorViewModel`, `EnrollmentViewModel`, `PasskeyViewModel`. Use cases: `GetEnabledAuthenticatorMethods`, `GetEnrolledAuthenticators`, `EnrollAuthenticator`, `VerifyAuthenticator`, `DeleteAuthenticationMethod`, `GetUserInfo` (each `…UseCase`).
- `AuthenticatorType` is a navigation argument, so `consumer-rules.pro` keeps its name.
- `AuthenticatorRoute.PasskeyEnable` and `PasskeyEnableScreen` are registered in `AuthenticatorSettingsNavigationHost`, but nothing navigates to them. Don't build on them.
- **Step-up.** An `Auth0Error.MfaRequired` from a My Account call makes `ErrorHandler` run `mfaRecoveryHandler`. That is Universal Login (`WebAuthProvider`) with the scheme, the scope and the My Account audience.
  - The new API credentials go into `TokenManager`, and the failed call is retried.
  - Nothing is written to the app's storage.
  - The methods list asks for one step-up covering both its scopes (`read:me:factors read:me:authentication_methods`), so the user signs in once.
  - A list screen doesn't reload when it comes back from the browser while a step-up runs (`UiError.waitsForStepUp`). The reload would cancel the step-up before it saves its token.
  - A closed or failed browser comes back from `mfaRecoveryHandler` as an `Auth0Error`, and `ErrorHandler` shows the error screen with Retry.

**Conventions to keep in this area:**

- My Account ViewModels expose `StateFlow` UI state. Where one has one-shot events (`EnrollmentViewModel`, `PasskeyViewModel`), they go on a `Channel` collected with `ObserveAsEvents`. Those channels are unbuffered; new code uses `Channel(Channel.BUFFERED)` (`STA-3`).
- Use cases return `Result<T, Auth0Error>` through `safeCall`.
- Repositories wrap every My Account API call in `withErrorMapping(scope) { fetchToken → MyAccountProvider.getMyAccount(token) → client.X().await() }`. (`UserRepositoryImpl` reads the app's own credentials and takes no scope.)

**Changing My Account:**

1. A use case `VerbNounUseCase` in `domain/usecase`, returning `Result<T, Auth0Error>` through `safeCall`, with its scope as a constant.
2. The function on the `MyAccountRepository` interface, and in `MyAccountRepositoryImpl` wrapped in `withErrorMapping(scope)`, getting its client from `MyAccountProvider` (`LAY-7`).
3. The scope in the table above.
4. A ViewModel exposing `StateFlow` state, and one-shot events on a buffered `Channel`. Wire the use case and the ViewModel factory in `UniversalComponentsModule`.
5. A screen: a route in `AuthenticatorRoute` and its `composable` in `AuthenticatorSettingsNavigationHost`. A new enum or Gson type used as a navigation argument needs a keep rule in `consumer-rules.pro` (as `AuthenticatorType` has; `API-2`). New words go in `strings.xml`, and sizes and colours come from `Auth0Theme` (`UI-1`, `UI-5`), even though older My Account code doesn't.
6. Tests with `data/FakeRequestImpl.kt` and `TestData.kt`.
7. EXAMPLES.md.

**Don't copy from this area into new code:**

- words hard-coded in `UiUtils`, `Extensions.kt` and screens;
- raw colours and sizes;
- Material `SnackbarHost`;
- showing `error.message` to the user;
- unbuffered event channels;
- its handling of secrets: follow `SEC-6` and `SEC-7` instead.

Fix them only in their own PRs (`STY-2`).
