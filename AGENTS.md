# AGENTS.md: Auth0 Universal Components for Android

This file is for AI coding tools that read `AGENTS.md` (Claude Code, GitHub Copilot's coding agent and code review, Cursor and similar) and for the people who review pull requests here. It says what the library is, where things are, and the rules a change follows. Guides for one area sit in an `AGENTS.md` next to that area's code ([§2.1](#21-where-to-look-first)).

**How to use it**

- Read the hard rules and the gate below, then the [§2.1](#21-where-to-look-first) row for your change and the guide it names. Read the KDoc of every file you edit: it carries rules too.
- Reviewing a PR: [§13](#13-pull-requests-and-review).
- Every rule in §4–§11 has an ID, such as `CON-2`. Cite it in reviews and PR descriptions. A PR that departs from a rule says why in its description, and a maintainer decides.
- **NEVER** marks the hard rules: breaking one leaks data, ships a defect, or breaks a process the team relies on. Only a maintainer can waive one, and the PR says why.
- Rules describe the target. Known gaps in today's code are tracked in issues labelled `agents-gaps`. New and changed code follows the rule; a gap is fixed in its own PR (`STY-2`).
- If this file and the code disagree, the code and its tests are what ships. Fix whichever is wrong in the same PR and say so in the PR description.
- List every rule: `grep -nE '^- \*\*[A-Z]+-[0-9]+\.' AGENTS.md`. Find one: `grep -n '\*\*CON-2\.' AGENTS.md`.
- If your tool reads only the start of this file, the hard rules and the gate below are what matter most.

**Hard rules.** A PR that breaks one is not ready:

- `API-2`: announce every breaking change.
- `LAY-3`, `CON-1`: one `EmbeddedAuthSteps` per sign-in session; **NEVER** call `EmbeddedAuthClient` outside it.
- `LAY-7`: **NEVER** construct a `MyAccountAPIClient` outside `MyAccountProvider`.
- `CON-3`: **NEVER** swallow a `CancellationException`.
- `ERR-5`: **NEVER** send again a request that may already have created something (a passkey sign-in or a passkey account creation that lost its connection).
- `SEC-1`: **NEVER** log a secret or personal data, and log only through `Logger`.
- `SEC-2`: a type that holds a secret or personal data overrides `toString`, with a test.
- `SEC-3`: **NEVER** reveal whether an account exists.
- `SEC-5`: show server words only where `SEC-5` lists.
- `SEC-6`, `SEC-7`, `SEC-8`: passwords and recovery codes live in memory only; a password shown as text and a new recovery code are behind `SecureWindow`; the library stores no credentials.
- `SEC-9`: **NEVER** commit tenant values, secrets, `local.properties`, or a switch of the sample app to the published AAR.
- `UI-2`: **NEVER** change an existing theme token's default.
- `STY-4`: **NEVER** add `@Suppress`, `@SuppressLint`, a baseline or a higher detekt threshold to pass a check. The one exception is `UNCHECKED_CAST` on a new ViewModel factory's `create`.
- `TST-11`: **NEVER** delete or weaken a test to make a change pass.
- [§14](#14-working-agreement-for-ai-agents): **NEVER** commit, push, open, merge, close, comment on or approve a PR, tag, or publish unless asked, each time.

**The gate.** Before a change is called done, this passes from the repository root ([§12](#12-build-ci-and-release)). It is the CI steps (`test.yml` runs `clean :universal_components:test`, `detekt.yml` runs `detekt`) without `clean`, plus the sample app:

```bash
./gradlew :universal_components:assembleRelease :universal_components:lint :universal_components:test detekt :app:assembleDebug
```

## Contents

1. [Project overview](#1-project-overview)
2. [Where things are](#2-where-things-are): [2.1 Where to look first](#21-where-to-look-first)
3. [Architecture](#3-architecture)
4. [Rules: public API and compatibility (API)](#4-rules-public-api-and-compatibility-api)
5. [Rules: layering (LAY)](#5-rules-layering-lay)
6. [Rules: concurrency and cancellation (CON)](#6-rules-concurrency-and-cancellation-con)
7. [Rules: state, events and errors (STA, ERR)](#7-rules-state-events-and-errors-sta-err)
8. [Rules: security and privacy (SEC)](#8-rules-security-and-privacy-sec)
9. [Rules: UI (UI)](#9-rules-ui-ui)
10. [Rules: parity, scope, style and docs (PAR, STY, DOC)](#10-rules-parity-scope-style-and-docs-par-sty-doc)
11. [Rules: testing (TST)](#11-rules-testing-tst)
12. [Build, CI and release](#12-build-ci-and-release)
13. [Pull requests and review](#13-pull-requests-and-review): [13.1 Opening a PR](#131-opening-a-pr), [13.2 Review checklist](#132-review-checklist), [13.3 Quick checks](#133-quick-checks)
14. [Working agreement for AI agents](#14-working-agreement-for-ai-agents)
15. [Keeping this file true](#15-keeping-this-file-true)

---

## 1. Project overview

The library gives Android apps ready-made Jetpack Compose screens for Auth0. Versions (Kotlin, AGP, Gradle, Compose, Auth0.Android) are in `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties` and the module `build.gradle` files, which also set minSdk and compileSdk. The library's own version is in `.version`.

| Product | Entry point | What it does |
|---|---|---|
| **My Account** | `AuthenticatorSettingsComponent()` | Lists, enrolls and removes the signed-in user's MFA authenticators and passkeys, through the My Account API (`MyAccountAPIClient`) with tokens from the app's `TokenProvider` |
| **Embedded login** | `EmbeddedLoginScreen(...)` | Native sign-in (email, phone or username, with a code or a password, or a passkey), then MFA when the tenant asks. Built on Auth0.Android's `EmbeddedAuthClient` |
| **Embedded sign-up** | `EmbeddedSignupScreen(...)`, or the "Sign up" link on the login | Creates an account with an email, a phone number or both, then a password and optionally a passkey. Same SDK, on a session of its own |
| **Shared** | `Auth0Theme`, `Auth0ThemeConfiguration`, `Auth0Toast`, `Auth0ToastHost` | Design tokens, and the one toast |

The library is in beta and published to Maven Central as `com.auth0.universalcomponents:universal-components`. Public APIs can still change, but every change is announced (`API-2`). Every screen entry point needs `Auth0UniversalComponents.initialize(...)` first, even in an app that uses only the embedded screens (My Account guide). `Auth0Theme` and the toast don't.

**Sibling repository:** [auth0/ui-components-ios](https://github.com/auth0/ui-components-ios) is the same product for iOS. What users and app developers see behaves the same on both (`PAR-1`); how it is built inside stays Android-idiomatic (`PAR-2`).

**Outside this repository:** [issues](https://github.com/auth0/ui-components-android/issues) (security problems go to `SEC-11`, never to issues); the iOS app, branch `main`; [Auth0.Android](https://github.com/auth0/Auth0.Android), whose embedded API lives on its `v5_development` branch (read it when `ERR-1` or `TST-6` depends on what the SDK does). If you can't reach one (no network, no access), say so in the PR instead of guessing.

**Words this file uses** (only those specific to this repo):

- **First factor:** the sign-in before MFA: a code, a password or a passkey. **Additional step:** what the server asks for after it, as a **continuation** (`InsufficientAuthorization`, `StepAnswer.Next`): an SDK answer that isn't a failure but "another step is needed".
- **Factor:** one way to answer MFA (push, phone text or voice, email, authenticator app, recovery code). **Eligible factors** are the ones the user can pick from now. **Round:** one list of factors (`MfaRound`).
- **Session:** the SDK client's sign-in state; it ends on most failures (`TST-6`). **Capabilities:** the steps `authorize` tells the server these screens can drive; the server offers only those.
- **Intent, outcome, command, effect:** what the user did; what the server answered; work to run; what the host does, once. **Reducer:** pure functions from (state, intent or outcome or clock event) to (new state, commands, effect). **Store:** what holds the state and runs the commands (`SignupViewModel`, `MfaEngine`). **Host:** a composable that collects state, draws and forwards taps (`LoginRenderingHost`, `SignupHost`, `MfaHost`). **Headless:** the app draws MFA itself, from an `MfaStepStream`.
- **Late answer:** a reply for a screen the user already left (`CON-4`). **Try again** repeats what failed; **Start over** leaves the flow for its first screen.
- **Embedded:** the native in-app login and sign-up, as opposed to Universal Login in a browser. **Step-up:** My Account sending the user through Universal Login when an API call needs MFA.
- **SDK:** Auth0.Android (`com.auth0.android:auth0`); this repository is "the library". **`Result`:** the library's own type (`domain/network/Result.kt`), not `kotlin.Result`.
- **Maintainer:** a member of the CODEOWNERS team ([§13](#13-pull-requests-and-review)). **PRD:** the product requirements document, not in this repository; where it and this file disagree, this file wins.

---

## 2. Where things are

Library code is under `universal_components/src/main/java/com/auth0/universalcomponents/` (paths below are relative to it); tests mirror it under `src/test`. What isn't obvious:

- **Two generations of code** ([§3.2](#32-two-generations-of-code)). My Account is the older code, at the package root (`domain/`, `data/`, `presentation/`, `di/`, `token/`). Embedded login, sign-up and MFA are the current code: `feature/embedded/` (sign-up in its `signup/`) and `feature/mfachallenge/`.
- **One door to the embedded SDK:** `data/embeddedauth/` (`EmbeddedAuthSteps`, `StepAnswer`). Only `di/UniversalComponentsModule` builds SDK clients ([§3.3](#33-dependency-injection)).
- **Shared UI** has one home each (`LAY-8`). Tokens are in `theme/`. Words are in `universal_components/src/main/res/values/strings.xml` (`UI-5`).
- **The library's manifest is empty on purpose** (`API-2`). Its `manifestPlaceholders` (`auth0Domain`, `auth0Scheme`) hold dummy values (`YOUR_DOMAIN`, `YOUR_SCHEME`) only so the SDK's manifest merges: keep them, add none.
- **R8 rules shipped to apps** are in `universal_components/consumer-rules.pro` and the repo-root `proguard/`. `proguard-rules.pro` is not shipped.
- **The sample app** `app/` depends on `project(":universal_components")`; `app/scripts/` creates a tenant for it ([§12](#12-build-ci-and-release)).

### 2.1 Where to look first

**Guides** sit next to the code they cover. Read the one for your area before you change it:

| Area | Guide |
|---|---|
| Embedded login | [`feature/embedded/AGENTS.md`](universal_components/src/main/java/com/auth0/universalcomponents/feature/embedded/AGENTS.md) |
| Embedded sign-up | [`feature/embedded/signup/AGENTS.md`](universal_components/src/main/java/com/auth0/universalcomponents/feature/embedded/signup/AGENTS.md) |
| MFA challenge | [`feature/mfachallenge/AGENTS.md`](universal_components/src/main/java/com/auth0/universalcomponents/feature/mfachallenge/AGENTS.md) |
| My Account | [`docs/agents/my-account.md`](docs/agents/my-account.md) |
| Theme and tokens | [`theme/AGENTS.md`](universal_components/src/main/java/com/auth0/universalcomponents/theme/AGENTS.md) |
| Toast | [`presentation/ui/components/toast/AGENTS.md`](universal_components/src/main/java/com/auth0/universalcomponents/presentation/ui/components/toast/AGENTS.md) |

**Where to start, and the tests:**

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
| Public API | the KDoc, EXAMPLES.md (§4) | `MfaStepTest`, `Auth0ThemeTokensTest`, `Auth0ToastMessageTest` |
| Logging or secrets | `utils/logging/Logger.kt` (§8) | the "never prints" tests |
| Wiring | `di/UniversalComponentsModule.kt` | |
| Build, CI, release | the `build.gradle` files, `gradle/`, `.github/` (§12) | |

---

## 3. Architecture

### 3.1 Layers

Each feature has these layers. MFA has no `di/` (the login's factory builds its repository), and My Account's layers sit at the package root.

| Layer | Holds | May use | Must not use |
|---|---|---|---|
| `domain/` | Models, errors that name a problem, repository interfaces, use cases (My Account) | Kotlin, SDK value types (`Credentials`, `PhoneDeliveryMethod`, `Factor`, `AuthenticationMethod`, `CharacterType`), `Parcelable` for navigation arguments | Compose, `R`, `@StringRes`, `Context`, presentation types, words for the user |
| `data/` | Repository implementations and mappers | The SDK: the only layer that calls it and reads its answers (`NextAction`, exceptions, `error_description`) | Compose, presentation types |
| `presentation/` | ViewModels, reducers, the MFA engine, composables | Everything above | SDK calls (My Account's `LoginHandler.kt` is the one exception: Universal Login for step-up). SDK value types such as `Credentials` are fine |
| `di/` | Factories | Everything | |

### 3.2 Two generations of code

- **My Account** is the older code: use cases, one shared `Auth0Error`, `UiError`, hard-coded words, raw sizes and colours, Material snackbars.
- **Embedded login, sign-up and MFA** are the current code: typed errors per feature, `EmbeddedAuthSteps`, pure reducers (sign-up and MFA; the login is still a ViewModel state machine), theme tokens, string resources.
- New code follows the current generation. Don't copy My Account patterns into it, and don't refactor My Account unless that is the task (`STY-2`).

### 3.3 Dependency injection

DI is manual: no Hilt or Koin, and don't add one (`STY-3`).

- `di/UniversalComponentsModule` builds everything. My Account screens call its `provide*ViewModelFactory()` functions inside `viewModel(factory = …)`.
- The embedded factories are `internal`. `provideLoginFlowViewModelFactory(...)` builds **one** `EmbeddedAuthSteps(EmbeddedAuthClient(account))` per login, shared by its repository and the MFA repository, so the first factor and MFA run on one SDK session. `provideSignupViewModelFactory(...)` builds a sign-up's own client, lazily, when its ViewModel is first created.
- Each `ViewModelProvider.Factory` creates one ViewModel class and throws `IllegalArgumentException` for any other.

### 3.4 How errors flow

**Embedded login, sign-up and MFA:**

```text
SDK request ─► EmbeddedAuthSteps.run ─► StepAnswer (Done / Next / Failed)
            ─► feature mapper ─► Result<T, LoginFailure | SignupFailure | MfaError>   (repositories throw only CancellationException)
            ─► ViewModel / reducer: decides which screen and where the error shows ─► presentation picks the words
```

`StepAnswer.Next` is the SDK's "another step is needed" (`EmbeddedAuthError.InsufficientAuthorization`). It is not a failure: it carries `actions`, a `reason` and the server's `description`.

**My Account:** `withErrorMapping(scope) { … }` in the repository throws an `Auth0Error`; the use case's `safeCall` returns `Result<T, Auth0Error>`; the ViewModel builds a `UiError(error, onRetry)` for the `ErrorHandler` composable.

### 3.5 State shapes

| Feature | Shape | Types |
|---|---|---|
| Login, first factor | A ViewModel state machine | `LoginIntent` ─► `LoginFlowViewModel.send` ─► `StateFlow<LoginState>`, plus `Flow<LoginEvent>` and `StateFlow<MfaResult?>` |
| Sign-up | MVI | `SignupIntent` / `SignupOutcome` ─► **pure** `SignupReducer` ─► `SignupUpdate(state, commands, effect)`; `SignupViewModel` shows the state, runs the commands and sends the effect |
| MFA | MVI | `MfaIntent` / `MfaOutcome` ─► **pure** `MfaReducer` ─► `MfaUpdate(state, commands, effect)`; `MfaEngine` is a plain class owned by `LoginFlowViewModel`, which runs the commands while the ViewModel acts on the effect |
| My Account | ViewModel + `StateFlow` | A `*UiState` `StateFlow` per ViewModel. `EnrollmentViewModel` and `PasskeyViewModel` also send one-shot events on an unbuffered `Channel` |

New embedded flow logic follows the sign-up/MFA shape: a pure reducer, and a store that runs its commands. Moving the login onto that shape is planned as a PR of its own; that PR updates §3.2, §3.5 and the login guide. Don't half-port it inside an unrelated change.

### 3.6 Threading, lifecycle and process death

- `LoginFlowViewModel`, `SignupViewModel`, `MfaEngine`, `ToastPresenter` and `SecureWindow` are **confined to the main thread**. Their state is plain, not atomic, because one thread keeps it safe.
- Composables collect state with `collectAsStateWithLifecycle()`, and one-shot events with `ObserveAsEvents` (collects while STARTED, on `Dispatchers.Main.immediate`). Headless MFA publishing is the one exception: it collects for as long as it is composed, on purpose.
- There is no `SavedStateHandle`. A rotation keeps the ViewModel; if Android ends the process, the flow starts again from its first screen (EXAMPLES.md, "Flow Behaviour"). Typing on a screen is kept with `rememberSaveable`, except passwords and recovery codes (`SEC-6`, `SEC-7`).

---

## 4. Rules: public API and compatibility (API)

- **API-1. New declarations are `internal` (or `private`) unless an app must call them.** The build has no `explicitApi()`, so choose by hand. Don't make an existing public declaration `internal` without following `API-2`, and don't add to the types that are public by accident (My Account's domain, data and ViewModel types).
- **API-2. A breaking change is announced.** These are breaking:
  - removing or changing a public declaration, or changing a parameter's order, name or default;
  - removing, renaming or reordering an enum or sealed case, or adding one to a type whose KDoc lacks the `else` line (`API-3`);
  - renaming or removing a string resource that apps override, or changing what its format arguments stand for (`API-7`);
  - changing a theme token's default (`UI-2`) or the default behaviour of a public screen;
  - moving to an Auth0.Android or androidx.credentials version that changes a type in our public signatures (for example `Auth0`, `Credentials`, `APICredentials`, `BaseCredentialsManager`, `CredentialManager`, `MyAccountAPIClient`, `Factor`, `AuthenticationMethod`, and `EmbeddedAuthException`, which `MfaError`'s KDoc tells apps to read from `cause`);
  - adding anything to the library's manifest: a permission, component, `<queries>`, `<uses-feature>` or placeholder;
  - adding, changing or removing a rule in `consumer-rules.pro` or the repo-root `proguard/`: they apply to every app that minifies;
  - raising what apps need: minSdk, compileSdk, the Java target, the Compose BOM, or any level in README "Requirements";
  - changing the namespace `com.auth0.universalcomponents` or the Maven coordinates.

  A breaking change needs the "Breaking change" box ticked in the PR, a line for the release notes, and a maintainer's agreement.
- **API-3. Public types grow without breaking callers.**
  - New fields go last, with a default; new theme tokens are appended with a default.
  - Types with `@JvmOverloads` (the MFA models in `MfaStep.kt`, `MfaConfiguration`, `EmbeddedEntryConfiguration`, `EmbeddedEntryMessages`) keep every shorter constructor, so a compiled app keeps working. Public classes without it (the theme classes, `PasskeyConfiguration`, `Auth0ToastMessage`, `Auth0ToastStyle`) grow only source-compatibly: when you add a field, add a "recompile" line to EXAMPLES.md.
  - `TokenProvider` is the one interface apps implement: a new member needs a default implementation.
  - `EmbeddedEntryParts` may gain pieces, because a custom `EmbeddedEntryLayout` draws only the ones it knows. A new piece leaves the screen usable when a layout doesn't place it, and EXAMPLES.md says so.
  - A new enum or sealed case is allowed only on a type whose KDoc tells apps to give a `when` an `else` branch (`MfaError`, `MfaFactorId`, `EmbeddedLoginPreference`, `onMfaError`'s parameter). Before you add a case to another public type, add that line to its KDoc.
  - `MfaStepTest` (by reflection), `Auth0ThemeTokensTest` and `Auth0ToastMessageTest` pin this (`TST-9`). Add the shortest constructor form of an `@JvmOverloads` type you grow. Models with a value-class parameter can't be pinned there: their constructors are mangled.
- **API-4. The shared names an app developer sees match ui-components-ios, up to each language's casing** (`Id` here, `ID` in Swift): types, model fields, callback names and message keys (`MfaStepStream`, `MfaResult`, `MfaPresentation`, `MfaFactorId`, `onMfaError`, `EmbeddedEntryConfiguration`, `EmbeddedLoginPreference`, `onAccountCreated` and others).
  - Names that follow each platform's idiom differ on purpose: `EmbeddedLoginScreen` / `EmbeddedSignupScreen` (iOS `…View`), `Auth0Toast` / `Auth0ToastHost` (iOS `Auth0ToastView`), and the theme types.
  - The MFA error type is `MfaError` on both platforms. A product spec, and a comment in the iOS `MfaError.swift`, say `MfaException`: ignore them and don't rename it (it would collide with the Auth0 SDK's naming).
- **API-5. The callback contracts hold.**
  - `onAuthenticated(credentials)` is called once, on the main thread. The library stores nothing: keeping the credentials is the app's job.
  - `onAccountCreated()` is called once, on the main thread, right after `onAuthenticated` returned, and only for an account the user just created (not when the server signed an existing user in, or when `onAuthenticated` threw). It is the **last** parameter, so a trailing lambda binds to it.
  - The library never catches what an app's callback throws (EXAMPLES.md tells apps it is theirs): don't wrap `onAuthenticated` in a try/catch. Callbacks run while the screen is STARTED.
  - Say all of this in the KDoc of a screen you touch.
- **API-6. Public configuration objects that hold composable lambdas have no `equals`** (`EmbeddedEntryConfiguration`, `MfaConfiguration`, `MfaScreens`). Their KDoc tells apps to build them once (`remember` or a constant).
- **API-7. String resource names that apps override are public API.** Promised: every `embedded_entry_*` and `auth0_mfa_*` name, and every other name that EXAMPLES.md or public KDoc tells apps to declare. Renaming or removing one, or changing what its `%1$s` / `%1$d` stands for, is breaking. Other names aren't promised, but Android lets an app override them anyway, so don't reuse a name for different words.
- **API-8. `MfaError` writes out `toString` for each case**, because R8 shortens class names. A new case writes its own and prints no server words or device name.
- **API-9. Public KDoc is the user documentation** (Dokka). Review checks it; detekt doesn't. A new public declaration's KDoc says what the app gets, each default, when each callback fires and on which thread, and the `else` line if the type may grow.

---

## 5. Rules: layering (LAY)

- **LAY-1. `domain/` holds no UI:** no Compose, `R`, `@StringRes`, `Context` or presentation types. Errors name the problem; the presentation layer picks the words (`EmbeddedLoginError.text()`, `SignupError.text()`, `MfaMessagesResolver`).
- **LAY-2. In the embedded flows, only `data/` reads the SDK's answers** (`NextAction`, its exceptions, `error_description`); SDK value types may reach presentation (§3.1). The readers are `data/embeddedauth/` (`EmbeddedAuthSteps`, `StepAnswer`, `ServerDescription.kt`); for the login `EmbeddedLoginRepositoryImpl`, `EmbeddedLoginErrorMapper` and `NextActionMapper`; for sign-up `SignupMenu.kt` (the only file that looks inside a sign-up `NextAction`), `SignupErrorMapper.kt` (the only sign-up file that interprets `error_description`) and `EmbeddedSignupRepositoryImpl`; for MFA `MfaRepositoryImpl`, `MfaFactorMapper` and `MfaErrorMapper`.
- **LAY-3. Only `UniversalComponentsModule` constructs an `EmbeddedAuthClient`.** Every embedded SDK call goes through `EmbeddedAuthSteps.run` (`CON-1`).
- **LAY-4. The login owns MFA; MFA never knows the login.** `LoginFlowViewModel` builds a new `MfaEngine(MfaReducer(factors), mfaRepository, hostScope = viewModelScope, onEffect = …)` for each visit and acts on its effects. MFA's engine, reducer, contract, repository and domain never import `feature.embedded`; only the MFA screens reuse the login's field components. The login may call MFA's `toMfaFactors()`.
- **LAY-5. Sign-up never touches the login's session, ViewModel, repository or state.** It has its own SDK client. It may draw with the login's screens, components and constants (`CodeCooldown.DEFAULT_WAIT`, `SERVER_ERROR_STATUS`, `EMAIL_PATTERN`, `LocalEmbeddedEntry`, `resendTitleRes`), with `answerSheet`, with MFA's `forDisplay` and `NO_CONTEXTUAL_ALTERNATES`, and with My Account's `Country` and country picker.
- **LAY-6. Screens draw and forward; ViewModels and reducers decide.**
  - What a tap means, and every business hand-off (signing in, starting or ending MFA, creating an account), is decided by the ViewModel or reducer and recorded in state. A composable only draws it.
  - A host (`LoginRenderingHost`, `SignupHost`, `MfaHost`) also owns the one `BackHandler`, the passkey sheet launch and the delivery of the app's callbacks.
  - `SecureWindow` is applied by `PasswordField` while a password shows as text, and by `LoginRenderingHost` while a new recovery code shows.
  - ViewModels, reducers and `MfaEngine` hold no `Context`, `Activity` or `Resources`: the host passes what a call needs (the Activity for a sheet, words through `getString`; `CON-8`, `LAY-1`).
- **LAY-7. Every `MyAccountAPIClient` comes from `MyAccountProvider.getMyAccount(token)`.** It sets the library's user agent for telemetry (`Auth0.UniversalComponents.Android` with `BuildConfig.VERSION_NAME`). `MyAccountProviderTest` pins the name, and that the app's own user agent is restored.
- **LAY-8. Shared UI lives in one place each; reuse it, don't fork it:** `presentation/ui/flow/` (flow buttons, step layout, header, loading, error and status screens, `flowSurface`); `feature/embedded/presentation/components/` (fields, nav bar, entry scaffold, alternatives); `feature/embedded/presentation/screens/` (the login's email, phone, code, delivery and success screens, which sign-up reuses); `presentation/ui/mfa/phone/` (`Country`, the country picker); `presentation/ui/components/toast/`; `presentation/ui/utils/` (`stepTransition`, `overlayTransition`, `SecureWindow`, `ObserveAsEvents`); `utils/` (`ElapsedRealtimeSource`, `answerSheet`, `logging/Logger`). `utils/CredentialManagerUtil.kt` (`getPasskey`, `createPasskey`) is the only way the embedded flows reach Credential Manager.

The commands in [§13.3](#133-quick-checks) check `LAY-1`, `LAY-3`, `LAY-4`, `LAY-5`, `LAY-7`, the no-`Context` part of `LAY-6` and the Credential Manager part of `LAY-8`. Review checks the rest.

---

## 6. Rules: concurrency and cancellation (CON)

- **CON-1. Every embedded SDK call goes through `EmbeddedAuthSteps.run`.** It holds a `Mutex`, runs the step in `withContext(NonCancellable)`, then calls `ensureActive()`. There is one instance per sign-in session: the login and MFA share one, and a sign-up has its own. Don't call `EmbeddedAuthClient` outside it, and don't make a second instance for a session that already has one.
- **CON-2. One request at a time is enforced in one place per layer.**
  - SDK: `EmbeddedAuthSteps`, because the client keeps the session inside itself and every answer changes it.
  - Login and sign-up repositories: a `Mutex` named `oneAtATime`, held from the first SDK step of a public call to its last. A public repository function never calls another (the lock isn't reentrant).
  - MFA: the engine's `request` lane orders every call; the repository has no lock (MFA guide).
  - ViewModel or reducer: a second tap while a request is in flight is dropped, not queued.
- **CON-3. `CancellationException` is not swallowed.** A catch rethrows it first, or rethrows it from its handler. `runCatching { … }` catches cancellation too, so its `getOrElse` must rethrow it.
  - A narrow `catch (e: SomeException)` for one specific type, at the call that throws it, is fine. A catch of `Exception` or `Throwable`, or a `runCatching`, is a catch boundary: don't add one (detekt's `TooGenericExceptionCaught` fails the first two).
  - The boundaries today turn a failure into a value: `EmbeddedAuthSteps.answerOf` (catches `Exception`) and `withErrorMapping` (My Account; catches `Throwable`), which carry `@Suppress("TooGenericExceptionCaught")`; `safeCall` (catches `Auth0Error`); `getPasskey` and `createPasskey` in `CredentialManagerUtil` (any `Exception` except cancellation becomes a `PasskeySignIn` or `PasskeyCreation`; an `Error` is rethrown); `answerSheet` (answers on cancellation, then rethrows).
  - The narrow catches today: `PasskeyViewModel` (`Auth0Error` and `CreateCredentialException`), `QREnrollmentScreen` (`WriterException`) and `DateUtil` (`DateTimeParseException`).
  - Embedded repositories return failures as values and throw nothing but cancellation. Embedded ViewModels, reducers and the MFA engine catch nothing.
- **CON-4. A started embedded SDK call always finishes; leaving only stops its answer from being heard.** Answers that arrive for a screen the user has left are dropped (MFA's few exceptions are in the MFA guide). After `MfaEngine.stop()`, everything is dropped.
- **CON-5. The main-thread types in [§3.6](#36-threading-lifecycle-and-process-death) are called only on the main thread.**
- **CON-6. A wait the user sees is measured on a `TimeSource`, never by counting ticks.** `ElapsedRealtimeSource` (`SystemClock.elapsedRealtime`) keeps counting while the device sleeps. The login stores a deadline (`CodeCooldown`); MFA and sign-up store seconds and subtract the measured time at each tick. Either way a frozen app catches up. Tests use virtual time (`TST-7`).
- **CON-7. Server-sent timing is clamped:** MFA's push poll to between 1 and 60 s (`CHECK_MS_RANGE`); resend waits are always the client's own 60 s. The rest is in the MFA guide.
- **CON-8. In embedded login and sign-up, start the passkey system sheet through `answerSheet`, in a coroutine launched with `CoroutineStart.UNDISPATCHED`, so it always answers, even when the screen leaves first.** The ViewModel never holds an `Activity`; the host passes the current one. The sheet must not hold the event collector, so launch it and don't await it (`SignupHost.kt` does this). My Account's passkey enrollment (`createCredential`) is outside this rule.

---

## 7. Rules: state, events and errors (STA, ERR)

- **STA-1. A screen's state is one sealed type with one case per screen** (`LoginState`, `SignupState`, `MfaState`). Don't add a Boolean or a nullable beside it for something a case already says, and keep an error in the case it belongs to.
- **STA-2. Every intent is checked against the current state, and dropped when it doesn't belong:** a tap on a button that was just replaced, a second tap while busy, a sheet answer nothing is waiting for. KDoc says this as "Counts only on/while …"; keep that wording true.
- **STA-3. Events are for what happens once; state is for what must survive a redraw.**
  - One-shot outcomes in embedded code are events or effects on `Channel(Channel.BUFFERED).receiveAsFlow()` (`LoginFlowViewModel`, `SignupViewModel`), collected with `ObserveAsEvents`. A rotation never repeats them.
  - MFA has no channel: the engine calls `onEffect`, and the login records each ending in one place, `finishMfa`.
  - What a redrawn app must still read is a `StateFlow` (such as `LoginFlowViewModel.mfaResult`).
  - My Account uses unbuffered `Channel()`s: don't copy them.
- **STA-4. A PR that adds a type, flag, lambda or state says in its description why an existing one can't be reused** (`STY-1`).
- **STA-5. A ViewModel's key includes every input whose change starts the flow again:** `"embedded-login:$connection:$preference:$signup:$passkey"`, `"embedded-login-signup:$connection:$passkey"`, `"embedded-signup:$connection:$passkey"`. No key tricks such as attempt counters. Factories are `remember`ed, so a recomposition doesn't build an SDK client.
- **ERR-1. Follow the SDK; don't re-model it.**
  - A failure the SDK reports stays a failure (`StepAnswer.Failed`). "Another step is needed" (`InsufficientAuthorization`) is `StepAnswer.Next`, a continuation, never a failure.
  - Repositories read the continuation's reason. Most reasons become typed errors (a wrong code, a wrong password, a refused passkey). The hand-over to MFA is reported as `EmbeddedLoginError.MfaRequired(factors)`, so the login can start MFA.
  - Use the SDK's defaults and the repo's types: `StepAnswer` and `Result<T, LoginFailure | SignupFailure | MfaError>` in embedded code; `Auth0Error`, `Result`, `safeCall` and `withErrorMapping` in My Account.
- **ERR-2. Keep the cause.** `Auth0Error.cause` is never null. `LoginFailure.cause` and `SignupFailure.cause` are null when no exception is behind them (a check the library makes itself, or a server answer that came as a continuation). Log a failure's cause once, where its feature logs failures (`LoginFlowViewModel.failed`, `EmbeddedSignupRepositoryImpl.failed` and `openSignup`, the `MfaEngine` failure log), and don't add another log of the same failure. Everything logged follows `SEC-1`.
- **ERR-3. In embedded login, sign-up and MFA, no SDK or developer text reaches the user.** An unmapped error becomes a typed "unknown" with generic words. The only server words ever shown are those in `SEC-5`. (My Account's older `ErrorHandler` doesn't follow this.)
- **ERR-4. The screen an error appears on, and where "Try again" leads, are behaviour.** They follow the tables in the feature guides and EXAMPLES.md "Flow Behaviour", which match the iOS app. Changing either is a behaviour change (`PAR-1`, `PAR-3`).
- **ERR-5. Retry what failed: check again, don't send again.**
  - A code or password check that got no answer can be submitted again. A push check retries quietly, without a second push.
  - A request that may have reached the server and created something is never sent again: a login passkey that lost its connection (the next tap gets a new challenge), or a sign-up account creation with a passkey that lost its connection (the sign-up ends). A sign-up account creation *without* a passkey that lost its connection offers "Try again", which sends it again, on purpose (EXAMPLES.md documents it).
  - The last step of a sign-in or sign-up is special: once the server issues the code, the SDK has already cleared its session, so a lost connection or 5xx on the token exchange that follows leaves nothing to retry on, and the flow ends.

---

## 8. Rules: security and privacy (SEC)

- **SEC-1. All logging goes through `utils/logging/Logger`.** Never use `android.util.Log`, `println` or `printStackTrace`.
  - Never log tokens, codes, passwords, recovery codes, passkey requests or responses, credentials, session values, or personal data (email, phone, name, device name).
  - Treat every log level as visible in apps' release builds. `consumer-rules.pro` has a rule meant to strip `Logger.d/i/v`; don't rely on it.
  - The message must be safe, and so must anything it prints: `${failure.error}` prints the error's fields.
  - A throwable may carry the server's `error_description`: pass one only at the places `ERR-2` names. Never log a passkey request or response, or a system exception that may repeat one; log its class name, as sign-up does.
  - The library never turns on the SDK's HTTP logging (`DefaultClient(enableLogging = …)`): it logs every request body, codes and passwords included. Apps must not turn it on in a release build. The sample app turns it on in every build; don't copy that into README or EXAMPLES snippets.
- **SEC-2. A type that holds a secret or personal data overrides `toString` to leave it out, and a test proves it.** Find the overrides with `grep -rn 'override fun toString' universal_components/src/main`. Don't log states, intents, events, commands, outcomes or models: many print what they hold with the default `toString`.
- **SEC-3. Never reveal whether an account exists.** A wrong password and an unknown account read the same (`InvalidPassword`); a username with no password step reads as a wrong password; a sign-up that finds an existing account signs that user in through `onAuthenticated`, with no "account exists" screen.
- **SEC-4. Show only the masked identifiers the server sent.** When the server hides all of it, the login and sign-up show what the user typed. MFA's default phone-code description names at most the last four digits the server shows, and uses generic words when it hides them all; the factor list row shows the number exactly as the server masked it.
- **SEC-5. Server words are shown only here.** Login: the server's own `error_description` for unclassified `AccessDenied` or `Unknown` errors that carry no SDK-made code (`serverDescription`), shown whole, and the words of a refused username (only for `InvalidRequest` while identifying). MFA: `MfaError.Unexpected.serverMessage` (the standard error screen cuts it to 200 characters; a replaced or headless screen gets the whole text and must cut it too). Sign-up: none. `StepAnswer.Next.description` is compared with known server tokens and phrases only, and never shown.
- **SEC-6. A typed password lives only in memory.**
  - Each flow keeps it in its ViewModel's `typedPassword` (`mutableStateOf`): `LoginFlowViewModel` and `SignupViewModel`. Never `rememberSaveable` or saved state. It is never trimmed.
  - Sign-up also holds it in `PasswordRequest` while the account request is out, and in `SignupRetry.ResendPassword` on the lost-connection screen (`keepsPassword`). It goes when that state is left.
  - The login clears it on every way out: rejection, a rate-limited check, failure, MFA starting, signing in, leaving the screen. A rate limit on another request from the password screen (such as "Email me a code") keeps it, because the user stays there.
  - "Show password" hides again on `ON_PAUSE` and when a request starts, and the window is secured (`SecureWindow`, `FLAG_SECURE`) while the password shows as text. `SecureWindow` secures the Activity's window only: a Dialog or bottom sheet that hosts the screen has its own window, which the app must secure.
- **SEC-7. Recovery codes are secrets.** A typed recovery code lives only in `remember`. While MFA shows a new recovery code, the window is secured, headless apps included. Copying it uses a sensitive clip that is taken back after 2 minutes, while the app's process is alive. Typed one-time codes (email, phone, authenticator app) are kept with `rememberSaveable`; they are short-lived and not treated as secrets.
- **SEC-8. The library stores no credentials.** Embedded features never touch a `CredentialsManager` or any storage. `TokenManager` caches My Account API credentials in memory only; My Account reads tokens through the app's `TokenProvider`, whose storage is the app's.
- **SEC-9. Never commit real tenant values or secrets.** `app/src/main/res/values/strings.xml` keeps its placeholders (`CLIENT_ID`, `DOMAIN`); the bootstrap script writes real values locally, so stage files by name and don't discard a developer's local values unless they ask. `app/build.gradle` and `gradle/libs.versions.toml` keep the sample on `project(":universal_components")`. `local.properties` stays untracked. Tests use made-up fixtures (`TestData.kt`, `EmbeddedAuthFakes.kt`).
- **SEC-10. Passkeys are off unless the app turns them on** with `EmbeddedLoginPasskey.Offered`. Off, the login doesn't tell the server it can use a passkey (no `VERIFY_PASSKEY`), and sign-up never reads the passkey offer (it still reads whether the server requires one, so it can say "Sign-up isn't available"). Sign-up offers a passkey only when the server's offer lists ES256 (COSE -7); an offer without it counts as no offer, and the offer goes to Credential Manager as the server sent it. My Account passkeys are set up through `PasskeyConfiguration` in `initialize`.
- **SEC-11. Security problems are reported through Auth0's [Responsible Disclosure Program](https://auth0.com/whitehat),** never in public issues, PRs or this file.

---

## 9. Rules: UI (UI)

`UI-3` and `UI-4` apply to embedded login, sign-up and MFA; My Account screens are older and don't follow them. UI is Jetpack Compose only: no `res/layout`, no Fragments.

- **UI-1. Embedded login, sign-up and MFA screens take every colour, font, spacing, size, shape and logo from `Auth0Theme`** (`.colors`, `.typography`, `.dimensions`, `.sizes`, `.shapes`, `.brand`). Don't write `Color(…)`, `.sp` or a bare `.dp` value in a screen; a sum of tokens (`spacingXl + spacingXxs`) counts as tokens, and font weight and family overrides fall under the same rule. For a one-off size, build it from existing tokens (a sum, or `heightIn(min = …)`); if that can't be done, ask a maintainer. Don't add a literal, and don't add a token for it (`UI-2`).
- **UI-2. Changing theme tokens.** Never change an existing token's default: every screen that uses it, in every app, would shift, and no screenshot test would catch it. A new token is added only when a design deliberately differs, never for a one-off number; it goes after the existing fields, with a default and KDoc. A screen reading a new token stops following an app's custom value for the old one. Heights follow the library's own `Auth0Sizes` defaults, even where a design file says otherwise.
- **UI-3. Progress shows on the control that sent the request, and the screen stays as it is** (`FlowPrimaryButton(isLoading = …)`, `LoginAlternativeButton`, `FlowTextButton`, `FlowLinkButton`). On a screen with several actions, only the tapped one spins. Full-screen loading is only for the first load, creating the account (`SignupState.Creating`), waiting for the app after `NoEligibleFactors`, MFA sending the only factor of the first round, and sign-up resending a password after a lost connection. A new MFA code screen goes in `MfaStandardScreens.kt` and reuses its private `MfaCodeEntry`; Verify spins from `model.isVerifying`. The push-approval spinner (`PushWaiting`) is a waiting screen the design asks for.
- **UI-4. While a request is in flight,** the code, password, recovery-code and sign-up fields stay enabled (a disabled field loses focus) but ignore what is typed; the login's one email, phone or username field is turned off; other actions are locked, not hidden. On the login and sign-up screens, Back is ignored and the top-bar arrow is disabled. In MFA the arrow stays active and the reducer drops the tap (MFA guide, "Back and Cancel").
- **UI-5. Every word a user sees is a string resource** in `universal_components/src/main/res/values/strings.xml`, with a prefix: `embedded_login_*`, `embedded_entry_*`, `embedded_signup_*`, `auth0_mfa_*` or `auth0_toast_*`. New drawables use `uc_`.
  - An app's resource with the same name replaces the library's, and the library's can replace the app's, so don't add generic names such as `search`, `loading` or `ic_email`.
  - Embedded screens also reuse a few unprefixed My Account strings (`phone_number_label`, `phone_number_placeholder`, `select_country`, `try_again`): don't add more.
  - Words an app can replace are read with `getString(id)` without format arguments, so a `%` in the app's word can't throw.
  - A string that only a screen reader hears gets a comment above it saying so, as `embedded_signup_continue_without_password_action` does.
  - Copy is the same as the iOS app's (`PAR-1`).
- **UI-6. There is one toast** (`Auth0Toast`, `Auth0ToastHost`). Don't write another; follow the toast guide.
- **UI-7. Screens change with `stepTransition(isForward)`** (280 ms, EaseInOut). The code and password screens of one person cross-fade instead, and sign-up sliding over the login uses `overlayTransition(opening)`. A `transitionIdentity` per screen makes sure a change of data alone doesn't animate.
- **UI-8. Compose basics.**
  - Mark `@Immutable` a public type that a composable takes as a parameter and whose fields don't change (`MfaConfiguration`, `EmbeddedEntryConfiguration`).
  - Create an `Auth0ToastMessage`, or any object meant as "one new thing", in an event handler. If it must come back from saved state, build it in a `remember` keyed on the event, as `SignupHost` does (`remember(verifiedKind, verifiedCount)`). Never build one bare in the body of a composable.
  - Remember lambdas and configuration that would otherwise be new on every recomposition. A screen with two inputs lets only one ask for focus when it appears (`requestFocusOnAppear`).
  - A public full-screen composable applies `Auth0Theme(themeConfiguration)` itself. A public building block that reads tokens (`Auth0Toast`, `Auth0ToastHost`) says in its KDoc and its EXAMPLES snippet that it needs `Auth0Theme` above it: `LocalAuth0Theme` throws otherwise.
- **UI-9. Keep the accessibility that exists** (polite live regions for inline errors, headings, `selectableGroup` and radio roles for delivery choices, content descriptions from strings). Every new interactive element, and every icon that carries meaning, gets a content description from a string resource (a decorative icon sets `contentDescription = null`), a 48 dp target, `heightIn(min = …)` rather than a fixed height, and text from `Auth0Theme.typography` (in `sp`, so font scale works). A full accessibility pass is planned separately: don't widen a PR for it, and don't remove what exists.

---

## 10. Rules: parity, scope, style and docs (PAR, STY, DOC)

- **PAR-1. What a user or an app developer sees behaves the same as [ui-components-ios](https://github.com/auth0/ui-components-ios):** the order of screens and methods, which errors show inline and which full screen, where "Try again" leads, the copy, and the public names (`API-4`).
- **PAR-2. Inside the library, use the idiomatic Android/Jetpack pattern:** unidirectional data flow, ViewModels, state holders, plain Kotlin types. Don't port iOS shapes (coordinators, routers, "interactors", protocol wrappers, always-equal action wrappers); if you propose one, give an Android reason. Test: is it a type or name an app developer sees? Then match iOS; otherwise use the Kotlin/Compose idiom.
  - On iOS a new MFA factor never edits the engine. Here `MfaReducer` knows the factor kinds, so a new factor edits it, and `MfaEngine` too when the factor needs a new command (MFA guide).
  - The login owns MFA here (`LAY-4`), and sign-up may reuse two MFA display helpers (`LAY-5`); iOS keeps both blind to MFA.
  - When no token fits, iOS adds one; here, ask a maintainer (`UI-1`, `UI-2`).
- **PAR-3. A user-facing fix or improvement that iOS doesn't have is not made on Android alone,** even a valid bug fix asked for in review. Raise it for both platforms, and reply that it is kept for parity. A deliberate difference is listed in the PR description and agreed with a maintainer.
- **PAR-4. Plan Android first.** Plan from the requirement and the Android code. Then compare with the iOS PR or design, as a table of gaps, Android-better practices (with a reason) and deliberate differences.
- **PAR-5. Don't write "iOS" in code comments, KDoc, strings or commit messages.** Describe the behaviour itself. In a PR description or a review reply, name the other platform only in the deliberate-differences line (`PAR-3`), the parity table (`PAR-4`), or a reply that keeps a change for parity (`PAR-3`). `AGENTS.md` files are the other exception.
- **STY-1. Lean code.** Reuse what exists (states, types, screens, helpers) before adding. No speculative abstractions. Keep a PR to its feature: an unrelated layout fix or refactor gets its own PR.
- **STY-2. Don't refactor, rename or "tidy" code outside the task,** and don't fix a known gap in passing. Each is its own PR, and `PAR-3` applies to anything a user sees.
- **STY-3. No new dependency, Gradle plugin, CI step or tool** (for example API dump or validators, Robolectric, Turbine, a DI framework, a detekt or lint baseline) unless a maintainer asks. Suggest it in one line instead.
- **STY-4. detekt reports nothing (`maxIssues: 0`), and you fit its rules by refactoring.**
  - Never add `@Suppress`, `@SuppressLint`, `tools:ignore`, a baseline, or a raised threshold in `config/detekt/detekt.yml` to get past a check. The one exception: a new ViewModel factory's `create` carries `@Suppress("UNCHECKED_CAST")`, as the existing factories do. There is no baseline file (detekt or lint); don't add one.
  - Make room with small, behaviour-neutral moves (a top-level private function, inlining a one-use helper), and say in the PR which existing code moved. Several limits fail **at** the number ([§12](#12-build-ci-and-release)).
  - detekt scans `src/test` as well as `src/main`.
  - The existing suppressions are narrow; don't add another (`grep -rn "@Suppress" universal_components/src/main --include='*.kt'`). Some older ones (`LongParameterList` in `ResolvedMfaMessages`, `UnusedParameter` on `MfaLoadingScreen`) predate this rule and stay as they are.
- **STY-5. Code style is enforced by detekt and its formatting rules** (`config/detekt/detekt.yml`): indentation, import order, no wildcard imports, line length (140 in main code, 200 in tests) and the `TODO:` ban. No tool checks trailing commas or named arguments, so review does: new multi-line parameter and argument lists use trailing commas, and a call that passes several values uses named arguments. Composables use PascalCase.
- **STY-6. Comments explain why, briefly:** one short KDoc line per new internal type (public ones follow `API-9`), an inline comment only where the reason isn't obvious, and no comment restating the code. A KDoc that is no longer true is a bug: fix it in the PR that makes it untrue.
- **STY-7. Naming.** Repositories are `XRepository` and `XRepositoryImpl`; ViewModels `XViewModel` with `XViewModelFactory`; My Account use cases `VerbNounUseCase`; screens `XScreen`; a pure rules file for one sign-up step `XStep.kt` (`SignupPasswordStep.kt`; `MfaStep.kt` holds public models); tests `XTest`. Use the words the code already uses (`Reducer`, `Engine`, `Host`, `Renderer`, `Store`); don't coin new ones.
- **STY-8. Words for MFA** (in new code and KDoc, strings, public KDoc, EXAMPLES.md and PR text): the login hands MFA an **additional step** (the server's continuation, `EmbeddedLoginError.MfaRequired`); the user picks from **eligible factors** (`NoEligibleFactors` when there are none); a **factor** is one way to prove who you are. Don't call MFA the "second" step or factor. Older internal KDoc does; leave it unless you are rewriting that line anyway (`STY-2`).
- **DOC-1. A feature PR updates `EXAMPLES.md`** when it changes public API or behaviour an app relies on, including "Flow Behaviour", the passkey setup notes and version requirements. Raising `auth0` in `libs.versions.toml` updates every "requires Auth0.Android" line in EXAMPLES.md and README in the same PR.
- **DOC-2. `CHANGELOG.md`, `.version` and the README's version line change only in the release PR** ([§12](#12-build-ci-and-release)).
- **DOC-3. README and EXAMPLES snippets must compile against the current API.**

---

## 11. Rules: testing (TST)

- **TST-1. The test stack is plain JVM unit tests** in `universal_components/src/test/`, with JUnit 4, MockK, Truth (`assertThat`) and kotlinx-coroutines-test. There is no Robolectric, Compose UI test or `androidTest` source set; don't add them (`STY-3`). `unitTests.returnDefaultValues = true` makes Android stubs return defaults, so mock a static with `mockkStatic` when its behaviour matters (`Log`, `SystemClock`, `TextUtils`, `Base64`). Words are tested with a MockK `Resources` and real `R.string` ids (`MfaMessagesTest`), never by reading `strings.xml`.
- **TST-2. What gets a test:** every new state, intent, branch, error mapping and retry path; ordering and race cases (a second tap, a late answer, leaving mid-request, cancellation, Back while busy); and a bug fix starts with a test that fails without the fix. There is no coverage gate: this list is the bar.
- **TST-3. Reducers and step files are tested as plain functions** (`SignupReducerTest`, `SignupPasswordTest`, `SignupPasskeyTest`, `MfaReducerTest`, `MfaStepMapperTest`): no dispatcher and no mocked collaborator. The SDK's `Credentials` is the one `mockk`, because it can't be built by hand.
- **TST-4. ViewModel and engine tests.**
  - ViewModel tests set `Dispatchers.setMain(StandardTestDispatcher())` in `@Before`, and `resetMain()` plus `clearAllMocks()` in `@After`; each sets this up itself. Engine tests (`MfaEngineTest`, `MfaEngineLockTest`) don't touch Main: they pass a scope.
  - Use `runTest` with `advanceUntilIdle`, `advanceTimeBy` and `runCurrent`. The repository interface is a MockK mock, and the reducer or engine is real. `CompletableDeferred` or `InFlightRequest` holds an answer "in flight". Collect effects and events in `backgroundScope` with `UnconfinedTestDispatcher(testScheduler)` when the first must be seen at once.
  - Undo `mockkObject` and `mockkStatic` in `@After` (`unmockkAll()` or `unmockkStatic`): `clearAllMocks()` doesn't, and all tests share one JVM.
  - Don't call `Auth0UniversalComponents.initialize` in a test: it can run once per process. Stub the object with `mockkObject` and `every`, and reset a process-wide singleton in `@After` through its `@VisibleForTesting` hook (`TokenManager.setInstance(null)`).
- **TST-5. Repository tests use a real `EmbeddedAuthSteps` around a MockK `EmbeddedAuthClient`.** Build SDK objects with the helpers in `test/.../data/embeddedauth/EmbeddedAuthFakes.kt` (`step`, `failingWith`, `sdkException`, `InFlightRequest`, `sdkInstance` and the offer and policy builders), which sit on My Account's `data/FakeRequestImpl.kt`. `sdkInstance` finds SDK constructors by reflection, so an Auth0.Android bump can break it at run time, not compile time: a bump runs the whole suite and fixes `sdkInstance` calls in the same PR. Extend these helpers rather than writing new ones.
- **TST-6. Test retries against a session that is really gone.** The SDK ends the session on every failure except a continuation (`InsufficientAuthorization`), a network error or a 5xx; on those it keeps its copy, though the server may have dropped its own. The last step is the exception: once the server issues the code, the SDK has already cleared its session, so a network error or 5xx on the token exchange ends the flow. A mocked `EmbeddedAuthClient` can't show this, so test the mapping and say so. A retry test shows the retry still works then: it opens a new session or ends the flow as designed. See `EmbeddedSignupRepositoryImplTest` ("a session that ended") and `EmbeddedLoginRepositoryImplTest` ("sessions", "retrying a step"). Each repository test builds the lost session by hand.
- **TST-7. Never wait for real time.** Countdowns use a virtual clock (`kotlin.time.TestTimeSource`, or the private `VirtualTimeSource` in `SignupViewModelTest` and `LoginFlowViewModelTest`); coroutine delays use the test scheduler. No `Thread.sleep`, and no real `delay` without virtual time.
- **TST-8. Every new secret or personal field gets a `toString` test** (`SEC-2`), named with "never prints", "never printed", "never written out" or "never writes … out", so `grep -rnE 'never (print|writ)' universal_components/src/test` finds them all.
- **TST-9. Public growth gets a compatibility test** (`API-3`): older constructor forms still compile and keep their defaults.
- **TST-10. Test names and layout.** Names are backticked: `subject - condition - outcome`, or `subject - outcome` when there is no condition, in plain words. Group with `// region` comments in a new test file with more than one theme. Separate arrange, act and assert with blank lines, and keep fixtures in a companion object or a private helper at the bottom. Test files mirror the main package.
- **TST-11. Never delete or weaken a test to make a change pass.** If behaviour changes on purpose, change the test and say so in the PR.

---

## 12. Build, CI and release

Use the JDK that matches the Java target in the module `build.gradle` files. CI is in `.github/workflows/`. The gate at the top of this file is its commands without `clean`, plus the sample app. To run one test class:

```bash
./gradlew :universal_components:testDebugUnitTest --tests "com.auth0.universalcomponents.feature.embedded.presentation.LoginFlowViewModelTest"
```

**What the gate and CI don't check:**

- **R8.** No module minifies, so no build here runs R8. Rules for apps go in `consumer-rules.pro` or the repo-root `proguard/`, never in `proguard-rules.pro` (not shipped). A new type that the SDK reads with Gson, that is a navigation argument, or that is loaded by name needs a rule: check it with a minified build of an app.
- **The published POM.** It lists only `implementation` dependencies, and silently drops any whose version can't be resolved. After a dependency change, read the generated POM (`generatePomFileForReleasePublication`).
- **Dokka.** CI doesn't run it, so a KDoc Dokka can't process first fails when a release is published. After you change public KDoc, run `./gradlew :universal_components:dokkaHtml`.
- **The sample app.** CI never builds `:app`. `:app:assembleDebug` proves the library builds only while `app/build.gradle` depends on `project(":universal_components")`.
- **Architecture.** No test checks imports: use the quick checks in [§13.3](#133-quick-checks).
- **A device.** For UI and flow changes, a green build is not enough: run the change through the sample app on a device before the PR is marked ready, on the minSdk API level and the newest API you have, named in the PR's Test Configuration. An agent without a device says so in the PR.

**The sample app** needs Node (the floor is the `engines` of its dependencies in `app/scripts/package-lock.json`) and the Auth0 CLI logged in (`auth0 login`) and pointed at the tenant (`auth0 tenants use <tenant-domain>`). Run `npm install` in `app/scripts`, then `npm run auth0:bootstrap <tenant-domain>`. It writes real values into `app/src/main/res/values/strings.xml`; never commit them (`SEC-9`).

**detekt** (`config/detekt/detekt.yml`) builds on detekt's default rules, scans `universal_components` main and test sources only (not `app/` or the Gradle scripts), and has no baseline.

- `TooManyFunctions`, `CyclomaticComplexMethod`, `LargeClass`, `LongMethod` and `LongParameterList` fail **at** their number, so a limit of 30 means at most 29. `ReturnCount` and `MaxLineLength` fail one above theirs.
- `@Composable` functions are not exempt from `LongParameterList`.
- Rules that need type resolution (`VarCouldBeVal`, `UnsafeCast`, `InjectDispatcher`) don't run, because the plain `detekt` task has no classpath. Write code that would pass them anyway: no hard-coded `Dispatchers.IO`, `Default` or `Unconfined` in new code.

**CI.**

- `detekt.yml` runs on pushes to branches of this repo and the merge queue, not on `pull_request`: run `detekt` yourself for a PR from a fork.
- Dependabot updates GitHub Actions only. Kotlin, AGP, Compose, Auth0.Android and every other dependency are bumped by hand, in a PR whose task is the bump (`DOC-1`, `API-2`).
- `CODEOWNERS` gives every path to `@auth0/project-dx-sdks-engineer-codeowner`.

**Release.** Releases have their own PR. Feature PRs never change `.version` or `CHANGELOG.md` (`DOC-2`).

1. Branch `release/<version>` from `main`. The name must be `release/` plus the exact text of `.version`: the workflow reads the release notes from that branch's PR, and fails without one. The release tool (`.shiprc`) bumps `.version` and the version in `README.md`. Add the `CHANGELOG.md` entry in the existing format, and update a changed dependency's version in `NOTICE.md`.
2. Open a PR titled `Release <version>`. Its body is the release notes (the CHANGELOG entry): the workflow publishes it as the GitHub release text.
3. On merge, `release.yml` runs the RL scan on the release AAR, stops if the tag already exists, uploads to the Maven Central staging repository and closes it, and creates the GitHub release (marked pre-release when the version contains `beta` or `alpha`). The publish job runs in the GitHub environment `release`, which needs a reviewer's approval before it starts. The workflow does not release the closed staging repository: a maintainer publishes it by hand in the Central Portal, and only then is the version on Maven Central. The tag and the release name are the bare version, with no `v`.
4. A manual run has no branch check: start it from `main`. It still needs the release PR for that version.

A publish run without `-PisSnapshot=false` publishes `<version>-SNAPSHOT` (`gradle/versioning.gradle`). Only the Maven coordinates change: `BuildConfig.VERSION_NAME` (and so the telemetry user agent) and the AAR's `versionName` stay `<version>`.

---

## 13. Pull requests and review

A **maintainer** is a member of `@auth0/project-dx-sdks-engineer-codeowner`, the team that `.github/CODEOWNERS` gives every file to.

### 13.1 Opening a PR

- Branches are `feature/<name>`, `fix/…` or `bugfix/…`, `docs/…`, `refactor/…`, and `task/…` for chores and tooling; releases are `release/<version>`.
- PRs are squash-merged. The commit subject is the PR title (with a single commit, that commit's subject), and the body is every commit message in the PR, so keep each one clean (`PAR-5`). Write the title as one plain sentence, for example "Create a passkey at the end of sign-up". A stacked PR says "Stacked on #N".
- Use `.github/PULL_REQUEST_TEMPLATE.md` and fill every section, with its headings as they are. Tick "Breaking change" for anything `API-2` lists, and add screenshots for a UI change. Inside Description, say what it adds in user terms, the failure paths and where each error shows, the public API added or changed, the docs changed (EXAMPLES.md), the visual changes for every app as a "For the release notes" line, any deliberate behaviour difference (`PAR-3`), and where a reviewer's attention is most useful ("Please look at"). A release PR's body is its release notes instead.

### 13.2 Review checklist

Authors run it before asking for review; reviewers use it while reviewing. Cite the rule ID in each comment, and mark it **must fix** (a rule or a defect), **should fix**, or **nit**. Don't ask for a fix to a known gap the PR doesn't touch (`STY-2`), or for a user-facing change that iOS lacks (`PAR-3`): ask for it on both platforms instead.

- [ ] **Why does it exist?** Every new type, flag, lambda and state has a purpose and duplicates nothing (`STA-4`, `STY-1`).
- [ ] **The rules for what it touches** (§4–§9): walk the rule IDs of each layer the PR changes, and check the guide's tables (where an error shows, where Try again leads, Back) for the area.
- [ ] **Parity and words.** Same behaviour as iOS, Android-idiomatic inside; "iOS" named only where `PAR-5` allows; "additional step" and "eligible factors", never "second factor" (`PAR-1`…`PAR-5`, `STY-8`).
- [ ] **Tests and docs.** A test for every new branch, ordering case and session loss (`TST-1`…`TST-11`); EXAMPLES.md and KDoc still true; no `.version`, `CHANGELOG.md` or README version change (`DOC-1`…`DOC-3`); this file updated if a rule, a public API or a command changed ([§15](#15-keeping-this-file-true)).
- [ ] **Scope and nothing local staged.** Nothing unrelated; no new tooling; no suppression, baseline or threshold bump; no tenant values or sample switch (`STY-2`…`STY-4`, `SEC-9`).
- [ ] **Gate green** ([§12](#12-build-ci-and-release)); UI changes run on a device.

### 13.3 Quick checks

Each gives the stated result on `main` today. A PR that changes the result says why.

```bash
M=universal_components/src/main/java/com/auth0/universalcomponents
K="--include=*.kt"
grep -rln $K "EmbeddedAuthClient(" $M        # only di/UniversalComponentsModule.kt   (LAY-3, CON-1)
grep -rln $K "MyAccountAPIClient(" $M        # only data/MyAccountProvider.kt         (LAY-7)
grep -rnE $K 'println\(|printStackTrace|android\.util\.Log' $M | grep -v utils/logging/Logger.kt     # nothing (SEC-1)
grep -rln $K "import com.auth0.universalcomponents.feature.embedded" $M/feature/mfachallenge \
  | grep -v /presentation/screens/        # nothing                                (LAY-4)
grep -rnE $K 'import com\.auth0\.universalcomponents\.feature\.embedded\.(presentation\.(LoginFlowViewModel|LoginState|LoginRenderingHost)|data\.repository|domain\.)' \
  $M/feature/embedded/signup              # nothing                                (LAY-5)
grep -rlE $K 'import (androidx\.compose|android\.content|androidx\.annotation\.StringRes|com\.auth0\.universalcomponents\.R$)' \
  $M/domain $M/feature/embedded/domain $M/feature/embedded/signup/domain $M/feature/mfachallenge/domain   # nothing (LAY-1)
find $M -name '*ViewModel.kt' -o -name '*Reducer.kt' -o -name 'MfaEngine.kt' | xargs grep -lE 'import android\.(content|app)\.'   # nothing (LAY-6)
grep -rln $K "import androidx.credentials" $M | grep -v -e utils/CredentialManagerUtil.kt -e Auth0UniversalComponents.kt \
  -e ui/passkeys/PasskeyViewModel.kt      # nothing                                (LAY-8, CON-8)
grep -rlE $K 'CredentialsManager|SharedPreferences|DataStore|KeyStore' $M/feature $M/data/embeddedauth   # nothing (SEC-8)
grep -rnE $K '[0-9]\.(dp|sp)\b|\bColor\(0x' $M/feature $M/presentation/ui/flow   # only literals that already exist; add none (UI-1)
grep -rhoE $K 'R\.string\.[a-z0-9_]+' $M/feature $M/presentation/ui/flow | sort -u \
  | grep -vE '^R\.string\.(embedded_login_|embedded_entry_|embedded_signup_|auth0_mfa_|auth0_toast_)'   # only the unprefixed strings named in UI-5
grep -rniE '\bios\b' $M universal_components/src/test universal_components/src/main/res --exclude=AGENTS.md   # nothing (PAR-5)
grep -rn $K "@Suppress" $M                # only the existing narrow ones           (STY-4)
grep -rn "Thread.sleep" universal_components/src/test     # nothing                (TST-7)
git diff --cached --name-only | grep -E 'strings.xml|app/build.gradle|libs.versions.toml|local.properties'   # nothing (SEC-9)
```

---

## 14. Working agreement for AI agents

- **Never commit, push (force-push included), rewrite history, open, merge, close, comment on, review or approve a PR or issue, create tags, or publish anything unless you are asked to,** each time. Making a branch when asked is not permission to commit to it.
- **Don't edit these unless the task is about them:** `config/detekt/detekt.yml`; `.github/`; `.version`, `CHANGELOG.md`, `.shiprc`; Gradle plugin and dependency versions; the R8 rules shipped to apps (`universal_components/consumer-rules.pro`, the repo-root `proguard/`), unless your change adds a type that needs a keep rule (`API-2`); the publish and version files (`gradle.properties`, `gradle/maven-publish.gradle`, `gradle/versioning.gradle`, `gradle/wrapper/`).
- **Stage files by name.** Never `git add -A`, `git add .`, `git add -u`, `git commit -a` or `git commit -am`. Never stage `app/src/main/res/values/strings.xml` with real tenant values, a local switch of `app/build.gradle` or `gradle/libs.versions.toml` to the published artifact, or `local.properties` (`SEC-9`).
- **Read before you write:** the guide for the area, the KDoc of the files you touch, and the tests that cover them. When the expected user-facing behaviour is unclear, check `auth0/ui-components-ios` `main` and ask; don't guess. If you can't reach it, say so.
- **Run the gate ([§12](#12-build-ci-and-release)) before you say a change is done,** and report failures as they are, with the output. Report what you didn't do: skipped steps, device checks you couldn't run, known differences.
- **When a review comment or a spec conflicts with a rule here,** say so with the rule ID rather than silently picking one. Push back only with verified facts; phrase unverified points as questions.
- **Claude Code reads this file only when there is no `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` in the working directory or above.** If you add one, put `@AGENTS.md` in it. Keep every `@name` in this file inside backticks: Claude Code imports a bare `@path`. A tool that doesn't read the guides in subdirectories gets them from the [§2.1](#21-where-to-look-first) table.

**Mistakes agents repeat:**

- Fixing a detekt finding with `@Suppress`, a baseline or a raised threshold, instead of refactoring (`STY-4`).
- Testing a retry only against a client that never loses its session: it passes while the real SDK fails (`TST-6`).
- Reading `Auth0UniversalComponents` in a preview or test: it throws until `initialize` runs. Pass fakes, or `ResolvedMfaMessages.from(context)` for words (`TST-4`).
- Adding a login method or a sign-up kind and missing a helper that silently falls back to email: the guide lists them.

---

## 15. Keeping this file true

Update this file, or the guide for the area, **in the same PR** when the PR:

- adds or changes a rule, or makes an exception to one;
- adds, renames or changes public API, a public default, or a callback contract;
- changes a command (build, test or release).

Reviewers check this ([§13.2](#132-review-checklist)). Keep entries short, and name files and types so they can be checked. Give a command instead of a count or a date, and link to the file that holds a version or a number instead of copying it.

- **Rule IDs are stable.** Never renumber or reuse one. To retire a rule, leave its line as `- **XXX-n. Retired.** See YYY-m.`
- Keep the hard rules and the gate inside the first few thousand characters: some tools read only the start of a long file.
