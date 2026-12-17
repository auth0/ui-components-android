# Architecture, terms and parity

Read when you need to know how the library is layered, where something lives, what a term in these files means, or how the Android and iOS apps relate. The rules that follow from this are in [rules-architecture.md](rules-architecture.md).

## What the library offers

The library gives Android apps ready-made Jetpack Compose screens for Auth0. Versions (Kotlin, AGP, Gradle, Compose, Auth0.Android) are in `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties` and the module `build.gradle` files, which also set minSdk and compileSdk. The library's own version is in `.version`.

| Product | Entry point | What it does |
|---|---|---|
| **My Account** | `AuthenticatorSettingsComponent()` | Lists, enrolls and removes the signed-in user's MFA authenticators and passkeys, through the My Account API (`MyAccountAPIClient`) with tokens from the app's `TokenProvider` |
| **Embedded login** | `EmbeddedLoginScreen(...)` | Native sign-in (email, phone or username, with a code or a password, or a passkey), then MFA when the tenant asks. Built on Auth0.Android's `EmbeddedAuthClient` |
| **Embedded sign-up** | `EmbeddedSignupScreen(...)`, or the "Sign up" link on the login | Creates an account with an email, a phone number or both, then a password and optionally a passkey. Same SDK, on a session of its own |
| **Shared** | `Auth0Theme`, `Auth0ThemeConfiguration`, `Auth0Toast`, `Auth0ToastHost` | Design tokens, and the one toast |

The library is in beta and published to Maven Central as `com.auth0.universalcomponents:universal-components`. Public APIs can still change, but every change is announced (`API-2`). Every screen entry point needs `Auth0UniversalComponents.initialize(...)` first, even in an app that uses only the embedded screens ([feature-my-account.md](feature-my-account.md)). `Auth0Theme` and the toast don't.

**Sibling repository:** [auth0/ui-components-ios](https://github.com/auth0/ui-components-ios) is the same product for iOS. What users and app developers see behaves the same on both (`PAR-1`); how it is built inside stays Android-idiomatic (`PAR-2`).

**Outside this repository:** [issues](https://github.com/auth0/ui-components-android/issues) (security problems go to `SEC-11`, never to issues); the iOS app, branch `main`; [Auth0.Android](https://github.com/auth0/Auth0.Android), whose embedded API lives on its `v5_development` branch (read it when `ERR-1` or `TST-6` depends on what the SDK does). If you can't reach one (no network, no access), say so in the PR instead of guessing.

**Words used in AGENTS.md and references/** (only those specific to this repo):

- **First factor:** the sign-in before MFA: a code, a password or a passkey. **Additional step:** what the server asks for after it, as a **continuation** (`InsufficientAuthorization`, `StepAnswer.Next`): an SDK answer that isn't a failure but "another step is needed".
- **Factor:** one way to answer MFA (push, phone text or voice, email, authenticator app, recovery code). **Eligible factors** are the ones the user can pick from now. **Round:** one list of factors (`MfaRound`).
- **Session:** the SDK client's sign-in state; it ends on most failures (`TST-6`). **Capabilities:** the steps `authorize` tells the server these screens can drive; the server offers only those.
- **Intent, outcome, command, effect:** what the user did; what the server answered; work to run; what the host does, once. **Reducer:** pure functions from (state, intent or outcome or clock event) to (new state, commands, effect). **Store:** what holds the state and runs the commands (`SignupViewModel`, `MfaEngine`). **Host:** a composable that collects state, draws and forwards taps (`LoginRenderingHost`, `SignupHost`, `MfaHost`). **Headless:** the app draws MFA itself, from an `MfaStepStream`.
- **Late answer:** a reply for a screen the user already left (`CON-4`). **Try again** repeats what failed; **Start over** leaves the flow for its first screen.
- **Embedded:** the native in-app login and sign-up, as opposed to Universal Login in a browser. **Step-up:** My Account sending the user through Universal Login when an API call needs MFA.
- **SDK:** Auth0.Android (`com.auth0.android:auth0`); this repository is "the library". **`Result`:** the library's own type (`domain/network/Result.kt`), not `kotlin.Result`.
- **Maintainer:** a member of the CODEOWNERS team ([git-workflow.md](git-workflow.md)). **PRD:** the product requirements document, not in this repository; where it and this file disagree, this file wins.

## Where things are

Library code is under `universal_components/src/main/java/com/auth0/universalcomponents/` (paths below are relative to it); tests mirror it under `src/test`. What isn't obvious:

- **Two generations of code** ([Two generations of code](#two-generations-of-code)). My Account is the older code, at the package root (`domain/`, `data/`, `presentation/`, `di/`, `token/`). Embedded login, sign-up and MFA are the current code: `feature/embedded/` (sign-up in its `signup/`) and `feature/mfachallenge/`.
- **One door to the embedded SDK:** `data/embeddedauth/` (`EmbeddedAuthSteps`, `StepAnswer`). Only `di/UniversalComponentsModule` builds SDK clients ([Dependency injection](#dependency-injection)).
- **Shared UI** has one home each (`LAY-8`). Tokens are in `theme/`. Words are in `universal_components/src/main/res/values/strings.xml` (`UI-5`).
- **The library's manifest is empty on purpose** (`API-2`). Its `manifestPlaceholders` (`auth0Domain`, `auth0Scheme`) hold dummy values (`YOUR_DOMAIN`, `YOUR_SCHEME`) only so the SDK's manifest merges: keep them, add none.
- **R8 rules shipped to apps** are in `universal_components/consumer-rules.pro` and the repo-root `proguard/`. `proguard-rules.pro` is not shipped.
- **The sample app** `app/` depends on `project(":universal_components")`; `app/scripts/` creates a tenant for it ([commands.md](commands.md)).

## Where to start, and the tests

| Change | Start in | Tests |
|---|---|---|
| Login screen or method | `feature/embedded/presentation/LoginFlowViewModel.kt`, `feature/embedded/data/repository/EmbeddedLoginRepositoryImpl.kt` | `LoginFlowViewModelTest`, `EmbeddedLoginRepositoryImplTest` |
| Sign-up | `feature/embedded/signup/presentation/SignupReducer.kt`, `feature/embedded/signup/data/mapper/SignupMenu.kt` | `SignupReducerTest`, `EmbeddedSignupRepositoryImplTest` |
| MFA factor or screen | `feature/mfachallenge/presentation/MfaReducer.kt`, `MfaEngine.kt`, `MfaStepMapper.kt` | `MfaReducerTest`, `MfaEngineTest`, `MfaStepMapperTest` |
| My Account | `presentation/viewmodel/`, `domain/usecase/`, `data/repository/` | `MyAccountRepositoryImplTest`, `EnrollmentViewModelTest` |
| Passkeys | `utils/CredentialManagerUtil.kt`, `utils/SheetAnswer.kt` (`CON-8`, `SEC-10`) | `CredentialManagerUtilTest` |
| Theme or token | `theme/` (`UI-2`) | `Auth0ThemeTokensTest` |
| Toast | `presentation/ui/components/toast/ToastPresenter.kt`, `ToastBehavior.kt` | `ToastPresenterTest`, `ToastBehaviorTest` |
| Words | `universal_components/src/main/res/values/strings.xml` (`UI-5`, `API-7`) | `MfaMessagesTest` |
| Public API | the KDoc, EXAMPLES.md ([rules-public-api.md](rules-public-api.md)) | `MfaStepTest`, `Auth0ThemeTokensTest`, `Auth0ToastMessageTest` |
| Logging or secrets | `utils/logging/Logger.kt` ([rules-security.md](rules-security.md)) | the "never prints" tests |
| Wiring | `di/UniversalComponentsModule.kt` | |
| Build, CI, release | the `build.gradle` files, `gradle/`, `.github/` ([commands.md](commands.md)) | |

## Architecture

### Layers

Each feature has these layers. MFA has no `di/` (the login's factory builds its repository), and My Account's layers sit at the package root.

| Layer | Holds | May use | Must not use |
|---|---|---|---|
| `domain/` | Models, errors that name a problem, repository interfaces, use cases (My Account) | Kotlin, SDK value types (`Credentials`, `PhoneDeliveryMethod`, `Factor`, `AuthenticationMethod`, `CharacterType`), `Parcelable` for navigation arguments | Compose, `R`, `@StringRes`, `Context`, presentation types, words for the user |
| `data/` | Repository implementations and mappers | The SDK: the only layer that calls it and reads its answers (`NextAction`, exceptions, `error_description`) | Compose, presentation types |
| `presentation/` | ViewModels, reducers, the MFA engine, composables | Everything above | SDK calls (My Account's `LoginHandler.kt` is the one exception: Universal Login for step-up). SDK value types such as `Credentials` are fine |
| `di/` | Factories | Everything | |

### Two generations of code

- **My Account** is the older code: use cases, one shared `Auth0Error`, `UiError`, hard-coded words, raw sizes and colours, Material snackbars.
- **Embedded login, sign-up and MFA** are the current code: typed errors per feature, `EmbeddedAuthSteps`, pure reducers (sign-up and MFA; the login is still a ViewModel state machine), theme tokens, string resources.
- New code follows the current generation. Don't copy My Account patterns into it, and don't refactor My Account unless that is the task (`STY-2`).

### Dependency injection

DI is manual: no Hilt or Koin, and don't add one (`STY-3`).

- `di/UniversalComponentsModule` builds everything. My Account screens call its `provide*ViewModelFactory()` functions inside `viewModel(factory = …)`.
- The embedded factories are `internal`. `provideLoginFlowViewModelFactory(...)` builds **one** `EmbeddedAuthSteps(EmbeddedAuthClient(account))` per login, shared by its repository and the MFA repository, so the first factor and MFA run on one SDK session. `provideSignupViewModelFactory(...)` builds a sign-up's own client, lazily, when its ViewModel is first created.
- Each `ViewModelProvider.Factory` creates one ViewModel class and throws `IllegalArgumentException` for any other.

### How errors flow

**Embedded login, sign-up and MFA:**

```text
SDK request ─► EmbeddedAuthSteps.run ─► StepAnswer (Done / Next / Failed)
            ─► feature mapper ─► Result<T, LoginFailure | SignupFailure | MfaError>   (repositories throw only CancellationException)
            ─► ViewModel / reducer: decides which screen and where the error shows ─► presentation picks the words
```

`StepAnswer.Next` is the SDK's "another step is needed" (`EmbeddedAuthError.InsufficientAuthorization`). It is not a failure: it carries `actions`, a `reason` and the server's `description`.

**My Account:** `withErrorMapping(scope) { … }` in the repository throws an `Auth0Error`; the use case's `safeCall` returns `Result<T, Auth0Error>`; the ViewModel builds a `UiError(error, onRetry)` for the `ErrorHandler` composable.

### State shapes

| Feature | Shape | Types |
|---|---|---|
| Login, first factor | A ViewModel state machine | `LoginIntent` ─► `LoginFlowViewModel.send` ─► `StateFlow<LoginState>`, plus `Flow<LoginEvent>` and `StateFlow<MfaResult?>` |
| Sign-up | MVI | `SignupIntent` / `SignupOutcome` ─► **pure** `SignupReducer` ─► `SignupUpdate(state, commands, effect)`; `SignupViewModel` shows the state, runs the commands and sends the effect |
| MFA | MVI | `MfaIntent` / `MfaOutcome` ─► **pure** `MfaReducer` ─► `MfaUpdate(state, commands, effect)`; `MfaEngine` is a plain class owned by `LoginFlowViewModel`, which runs the commands while the ViewModel acts on the effect |
| My Account | ViewModel + `StateFlow` | A `*UiState` `StateFlow` per ViewModel. `EnrollmentViewModel` and `PasskeyViewModel` also send one-shot events on an unbuffered `Channel` |

New embedded flow logic follows the sign-up/MFA shape: a pure reducer, and a store that runs its commands. Moving the login onto that shape is planned as a PR of its own; that PR updates "Two generations of code" and "State shapes" here and [feature-embedded-login.md](feature-embedded-login.md). Don't half-port it inside an unrelated change.

### Threading, lifecycle and process death

- `LoginFlowViewModel`, `SignupViewModel`, `MfaEngine`, `ToastPresenter` and `SecureWindow` are **confined to the main thread**. Their state is plain, not atomic, because one thread keeps it safe.
- Composables collect state with `collectAsStateWithLifecycle()`, and one-shot events with `ObserveAsEvents` (collects while STARTED, on `Dispatchers.Main.immediate`). Headless MFA publishing is the one exception: it collects for as long as it is composed, on purpose.
- There is no `SavedStateHandle`. A rotation keeps the ViewModel; if Android ends the process, the flow starts again from its first screen (EXAMPLES.md, "Flow Behaviour"). Typing on a screen is kept with `rememberSaveable`, except passwords and recovery codes (`SEC-6`, `SEC-7`).

## Parity with iOS (PAR)

- **PAR-1. What a user or an app developer sees behaves the same as [ui-components-ios](https://github.com/auth0/ui-components-ios):** the order of screens and methods, which errors show inline and which full screen, where "Try again" leads, the copy, and the public names (`API-4`).
- **PAR-2. Inside the library, use the idiomatic Android/Jetpack pattern:** unidirectional data flow, ViewModels, state holders, plain Kotlin types. Don't port iOS shapes (coordinators, routers, "interactors", protocol wrappers, always-equal action wrappers); if you propose one, give an Android reason. Test: is it a type or name an app developer sees? Then match iOS; otherwise use the Kotlin/Compose idiom.
  - On iOS a new MFA factor never edits the engine. Here `MfaReducer` knows the factor kinds, so a new factor edits it, and `MfaEngine` too when the factor needs a new command ([feature-mfa-challenge.md](feature-mfa-challenge.md)).
  - The login owns MFA here (`LAY-4`), and sign-up may reuse two MFA display helpers (`LAY-5`); iOS keeps both blind to MFA.
  - When no token fits, iOS adds one; here, ask a maintainer (`UI-1`, `UI-2`).
- **PAR-3. A user-facing fix or improvement that iOS doesn't have is not made on Android alone,** even a valid bug fix asked for in review. Raise it for both platforms, and reply that it is kept for parity. A deliberate difference is listed in the PR description and agreed with a maintainer.
- **PAR-4. Plan Android first.** Plan from the requirement and the Android code. Then compare with the iOS PR or design, as a table of gaps, Android-better practices (with a reason) and deliberate differences.
- **PAR-5. Don't write "iOS" in code comments, KDoc, strings or commit messages.** Describe the behaviour itself. In a PR description or a review reply, name the other platform only in the deliberate-differences line (`PAR-3`), the parity table (`PAR-4`), or a reply that keeps a change for parity (`PAR-3`). `AGENTS.md` files are the other exception.
