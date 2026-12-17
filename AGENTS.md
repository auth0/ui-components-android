# AGENTS.md: Auth0 Universal Components for Android

This file is for AI coding tools that read `AGENTS.md` at the repository root (Claude Code, GitHub Copilot's coding agent and code review, Cursor and similar) and for the people who review pull requests here. It says what the library is, how it is built, and the rules every change must follow.

**How to use it**

- Read this header, the hard rules, [§1.2](#12-words-this-file-uses) and [§16](#16-working-agreement-for-ai-agents) first. Then read the [§2.1](#21-where-to-look-first) row for your change, the [§12](#12-feature-guides) guide it names, the rules for the layers you touch (§4–§11), and the KDoc of every file you edit: the KDoc carries rules too. Before your first change in this repo, read the whole file once.
- Reviewing a PR: [§15.3](#153-reviewing), then the [§15.2](#152-review-checklist) checklist, then the §12 guide for the area.
- Every rule in §4–§11 has an ID, such as `CON-2`. Cite it in reviews and in PR descriptions. The guides and working rules in §12–§16 bind the same way; cite them by section and heading, for example "§12.3 Back and Cancel".
- Every rule is binding. A PR that breaks one is not ready unless the PR says why and a maintainer agrees.
- **NEVER** marks the hard rules below: breaking one leaks data, ships a defect, or breaks a process the team relies on. Only a maintainer can waive one, and the PR says why.
- Rules describe the target. [§17](#17-known-gaps-and-drift) lists where today's code doesn't meet them yet. New and changed code follows the rule.
- If this file and the code disagree, the code and its tests are what ships. Fix whichever is wrong in the same PR and say so in the PR description, unless the difference is already listed in §17 (then it is its own PR, `STY-2`).
- This file changes with the code: see [§18](#18-keeping-this-file-true).
- List every rule: `grep -nE '^- \*\*[A-Z]+-[0-9]+\.' AGENTS.md`. Find one: `grep -n '\*\*CON-2\.' AGENTS.md`.
- If your tool reads only the start of this file, the hard rules and the gate below are the part that matters most.

**Hard rules.** A PR that breaks one is not ready:

- `API-2`: announce every breaking change.
- `LAY-3`, `CON-1`: one `EmbeddedAuthSteps` per sign-in session; **NEVER** call `EmbeddedAuthClient` outside it.
- `LAY-7`: **NEVER** construct a `MyAccountAPIClient` outside `MyAccountProvider`.
- `CON-3`: **NEVER** swallow a `CancellationException`.
- `ERR-5`: **NEVER** send again a request that may already have created something (a passkey sign-in or a passkey account creation that lost its connection).
- `SEC-1`: **NEVER** log a secret or personal data, and log only through `Logger`.
- `SEC-2`: a type that holds a secret or personal data overrides `toString`, with a test.
- `SEC-3`: **NEVER** reveal whether an account exists.
- `SEC-5`: **NEVER** show server words except where `SEC-5` lists.
- `SEC-6`, `SEC-7`: passwords and recovery codes are secrets: in memory only. A password shown as text, and a new recovery code, are behind `SecureWindow`.
- `SEC-8`: the library stores no credentials.
- `SEC-9`: **NEVER** commit tenant values, secrets, `local.properties`, or a switch of the sample app to the published AAR.
- `UI-2`: **NEVER** change an existing theme token's default.
- `STY-4`: **NEVER** add `@Suppress`, `@SuppressLint`, a baseline or a higher detekt threshold to pass a check. The one exception is `UNCHECKED_CAST` on a new ViewModel factory's `create`.
- `TST-11`: **NEVER** delete or weaken a test to make a change pass.
- [§16](#16-working-agreement-for-ai-agents): **NEVER** commit, push, open, merge, close, comment on or approve a PR, tag, or publish unless asked, each time.

**The gate.** Before a change is called done, all of these pass ([§13](#13-build-and-verify)): `./gradlew :universal_components:assembleRelease :universal_components:lint :universal_components:test detekt :app:assembleDebug`.

## Contents

1. [Project overview](#1-project-overview): [1.1 Toolchain](#11-toolchain), [1.2 Words this file uses](#12-words-this-file-uses), [1.3 Outside this repository](#13-outside-this-repository)
2. [Repository map](#2-repository-map): [2.1 Where to look first](#21-where-to-look-first)
3. [Architecture](#3-architecture): [3.1 Layers](#31-layers), [3.2 Two generations of code](#32-two-generations-of-code), [3.3 Dependency injection](#33-dependency-injection), [3.4 How errors flow](#34-how-errors-flow), [3.5 State shapes](#35-state-shapes), [3.6 Threading, lifecycle and process death](#36-threading-lifecycle-and-process-death)
4. [Rules: public API and compatibility (API)](#4-rules-public-api-and-compatibility-api)
5. [Rules: layering (LAY)](#5-rules-layering-lay)
6. [Rules: concurrency and cancellation (CON)](#6-rules-concurrency-and-cancellation-con)
7. [Rules: state, events and errors (STA, ERR)](#7-rules-state-events-and-errors-sta-err)
8. [Rules: security and privacy (SEC)](#8-rules-security-and-privacy-sec)
9. [Rules: UI (UI)](#9-rules-ui-ui)
10. [Rules: parity, scope, style and docs (PAR, STY, DOC)](#10-rules-parity-scope-style-and-docs-par-sty-doc): [10.1 Parity with iOS](#101-parity-with-ios), [10.2 Scope and style](#102-scope-and-style), [10.3 Docs](#103-docs)
11. [Rules: testing (TST)](#11-rules-testing-tst)
12. [Feature guides](#12-feature-guides): [12.1 Embedded login](#121-embedded-login-first-factor), [12.2 Embedded sign-up](#122-embedded-sign-up), [12.3 MFA challenge](#123-mfa-challenge), [12.4 My Account](#124-my-account), [12.5 Theme and design tokens](#125-theme-and-design-tokens), [12.6 Toast](#126-toast)
13. [Build and verify](#13-build-and-verify)
14. [CI and release](#14-ci-and-release): [14.1 CI](#141-ci-githubworkflows), [14.2 Release](#142-release)
15. [Pull requests and the review checklist](#15-pull-requests-and-the-review-checklist): [15.1 Opening a PR](#151-opening-a-pr), [15.2 Review checklist](#152-review-checklist), [15.3 Reviewing](#153-reviewing), [15.4 Quick checks](#154-quick-checks)
16. [Working agreement for AI agents](#16-working-agreement-for-ai-agents)
17. [Known gaps and drift](#17-known-gaps-and-drift): [17.1 Behaviour and correctness](#171-behaviour-and-correctness), [17.2 Privacy](#172-privacy), [17.3 Docs and KDoc that are not true](#173-docs-and-kdoc-that-are-not-true), [17.4 Public by accident](#174-public-by-accident), [17.5 Code health](#175-code-health)
18. [Keeping this file true](#18-keeping-this-file-true)

---

## 1. Project overview

The library gives Android apps ready-made Jetpack Compose screens for Auth0.

| Product | Entry point | What it does | Built on |
|---|---|---|---|
| **My Account** | `AuthenticatorSettingsComponent()` | Lists, enrolls and removes the signed-in user's MFA authenticators (authenticator app, push, SMS, email, recovery code) and passkeys | Auth0 My Account API (`MyAccountAPIClient`), with tokens from the app's `TokenProvider` |
| **Embedded login** | `EmbeddedLoginScreen(...)` | Native sign-in: email with a code or a password, phone with a code (text or voice) or a password, username with a password, or a passkey. Then MFA when the tenant asks: push, phone code (text or voice), email code, authenticator app, recovery code | Auth0.Android `EmbeddedAuthClient` |
| **Embedded sign-up** | `EmbeddedSignupScreen(...)`, or the "Sign up" link on the login | Creates an account with an email, a phone number or both (each confirmed with a code), then a password when the connection asks for one, and optionally a passkey | Auth0.Android `EmbeddedAuthClient`, on a session of its own |
| **Shared** | `Auth0Theme`, `Auth0ThemeConfiguration`, `Auth0Toast`, `Auth0ToastHost` | Design tokens, and the one toast | — |

> **Beta.** The library is published to Maven Central as `com.auth0.universalcomponents:universal-components`. The version is in `.version`. Public APIs can still change, but every change to them is announced (`API-2`).

Every screen entry point (`AuthenticatorSettingsComponent`, `EmbeddedLoginScreen`, `EmbeddedSignupScreen`) needs `Auth0UniversalComponents.initialize(...)` first, with a `TokenProvider` and a callback `scheme`, even in an app that uses only the embedded screens ([§12.4](#124-my-account)). `Auth0Theme` and the toast don't.

**Sibling repository:** [auth0/ui-components-ios](https://github.com/auth0/ui-components-ios) is the same product for iOS. What users and app developers see must behave the same on both (`PAR-1`). How it is built inside stays Android-idiomatic (`PAR-2`).

### 1.1 Toolchain

| | Version | Where it is set |
|---|---|---|
| minSdk / compileSdk | 30 / 36 (the sample app targets 36) | `universal_components/build.gradle`, `app/build.gradle` |
| Java / JVM target | 17 | both module `build.gradle` files |
| Kotlin | 2.2.20 | `gradle/libs.versions.toml` |
| Android Gradle Plugin / Gradle | 8.11.2 / 8.13 | `libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties` |
| Compose BOM | 2024.09.00. Material 3 takes its version from it; other dependencies can pull Compose libraries higher, so read resolved versions in the generated POM | `libs.versions.toml` |
| Auth0.Android (`com.auth0.android:auth0`) | read the catalog | `libs.versions.toml` |
| androidx.credentials (passkeys) | 1.5.0 | `libs.versions.toml` |
| detekt (+ formatting) / Dokka | 1.23.8 / 2.0.0 | `libs.versions.toml`, root `build.gradle` |
| Nexus publish plugin | 2.0.0 | root `build.gradle` (outside the catalog) |
| Tests | JUnit 4.13.2, MockK 1.14.6, Truth 1.1.5, kotlinx-coroutines-test 1.7.3 | `libs.versions.toml` |

- If this table and `libs.versions.toml` disagree, the toml wins. README "Requirements" repeats some of these numbers: change both together.
- detekt 1.23.8 parses code with Kotlin 2.0.21. If it can't parse newer syntax, rewrite the code; don't suppress the finding.

### 1.2 Words this file uses

- **First factor:** the sign-in before MFA: a code, a password or a passkey. `LoginFlowViewModel` runs it.
- **Additional step:** what the server asks for after the first factor. It arrives as a **continuation** (`InsufficientAuthorization`, `StepAnswer.Next`): an SDK answer that isn't a failure but "another step is needed".
- **Factor:** one way to answer MFA: push, phone (text or voice), email, authenticator app, recovery code. **Eligible factors** are the ones the user can pick from now.
- **Round:** one list of factors (`MfaRound`). The server asking for one more factor starts the next round; "Verify another way" goes back to the same round's list.
- **Session:** the SDK client's sign-in state. It ends on most failures (`TST-6`).
- **Gate:** the five build commands in §13 ("the gate is green", "run the gate"). `EmbeddedAuthSteps` is not a gate: it is the one way to the embedded SDK (`CON-1`).
- **Intent, outcome, command, effect:** what the user did; what the server answered; work to run; what the host does, once.
- **Reducer:** a class of pure functions from (state, and an intent, an outcome, or a clock or lifecycle event) to (new state, commands, effect).
- **Store:** what holds the state and runs the commands (`SignupViewModel`; `MfaEngine` for MFA).
- **Engine:** `MfaEngine`, a plain class that runs one MFA visit.
- **Host:** a composable that collects state, draws and forwards taps. `LoginRenderingHost` and `SignupHost` also handle events or effects and hold the one `BackHandler`. `MfaHost` only draws the engine's state; it sits inside `LoginRenderingHost`, whose `BackHandler` covers MFA.
- **Renderer:** maps a screen plan to a composable (`LoginRenderer`).
- **Headless:** the app draws MFA itself, from an `MfaStepStream`.
- **Hand-off:** giving the credentials to the app's `onAuthenticated`.
- **Late answer:** a reply for a screen the user already left (`CON-4`).
- **Ending:** how one MFA visit finished, recorded once in `finishMfa`.
- **Try again / Start over:** Try again repeats what failed; Start over leaves the flow for its first screen. Where each leads is in §12.
- **R8, RL scan, SCA:** Android's code shrinker; the ReversingLabs scan of the release AAR; the Snyk dependency scan.
- **SDK:** Auth0.Android (`com.auth0.android:auth0`). This repository is "the library" (some older KDoc and README text says "SDK" for it).
- **Embedded:** the native, in-app login and sign-up, as opposed to Universal Login in a browser. **Step-up:** My Account sending the user through Universal Login when an API call needs MFA.
- **Capabilities:** the list of steps `authorize` tells the server these screens can drive; the server offers only those.
- **`Result`:** the library's own type (`domain/network/Result.kt`), not `kotlin.Result` (which `runCatching` returns).
- **Fixable, Transient, Fatal:** sign-up's error groups: shown inline; full screen with "Try again"; full screen with "Start over" ([§12.2](#122-embedded-sign-up)).
- **Maintainer:** a member of the CODEOWNERS team ([§15](#15-pull-requests-and-the-review-checklist)).
- **PRD:** the product requirements document. It isn't in this repository; where it and this file disagree, this file wins.

### 1.3 Outside this repository

- **Issues:** <https://github.com/auth0/ui-components-android/issues>. Security problems go to `SEC-11`, never to issues.
- **iOS app:** <https://github.com/auth0/ui-components-ios>, branch `main`.
- **SDK:** <https://github.com/auth0/Auth0.Android>. The embedded API lives on its `v5_development` branch; this library pins the version in §1.1. Read it when `ERR-1` or `TST-6` depends on what the SDK does.
- **Maintainers:** see [§15](#15-pull-requests-and-the-review-checklist).
- Can't reach one of these (no network, no access)? Say so in the PR rather than guessing (§16, "Report what you didn't do").

---

## 2. Repository map

```text
ui-components-android/
├── universal_components/                  # The library (AAR) published to Maven Central
│   ├── build.gradle                       # minSdk 30, compileSdk 36, Java 17; BuildConfig.VERSION_NAME comes from .version;
│   │                                      #   its manifestPlaceholders (YOUR_DOMAIN, YOUR_SCHEME) only let the SDK manifest merge: keep them, add none
│   ├── consumer-rules.pro                 # R8 rules shipped to apps: SDK Gson models, AuthenticatorType, and a rule meant to strip Logger d/i/v (SEC-1)
│   ├── proguard-rules.pro                 # Comments only, and not shipped: rules for apps go in consumer-rules.pro
│   └── src/
│       ├── main/java/com/auth0/universalcomponents/
│       │   ├── Auth0UniversalComponents.kt    # initialize(...) and PasskeyConfiguration
│       │   ├── token/                         # TokenProvider (the app implements it), DefaultTokenProvider
│       │   ├── di/                            # UniversalComponentsModule (manual DI) and the My Account ViewModel factories
│       │   ├── domain/                        # My Account: models, Auth0Error, Result + safeCall, repository interfaces, use cases
│       │   ├── data/                          # My Account: TokenManager, MyAccountProvider, repositories, mappers, withErrorMapping
│       │   │   └── embeddedauth/              # EmbeddedAuthSteps (the one way to the embedded SDK), StepAnswer, serverDescription
│       │   ├── feature/
│       │   │   ├── embedded/                  # Embedded login. Public entry files sit at this level:
│       │   │   │   │                          #   EmbeddedLoginScreen, EmbeddedSignupScreen, EmbeddedEntryConfiguration,
│       │   │   │   │                          #   EmbeddedLoginPreference, EmbeddedLoginSignup, EmbeddedLoginPasskey
│       │   │   │   ├── domain/                # LoginOption, EmbeddedLoginError + LoginFailure, CodeDelivery, EmbeddedLoginRepository
│       │   │   │   ├── data/                  # EmbeddedLoginRepositoryImpl, EmbeddedLoginErrorMapper, NextActionMapper
│       │   │   │   ├── di/                    # LoginFlowViewModelFactory
│       │   │   │   ├── presentation/          # LoginFlowViewModel, LoginState (+ LoginIntent, LoginEvent), LoginRenderer,
│       │   │   │   │   │                      #   LoginRenderingHost, CodeCooldown, EmbeddedEntryInternals
│       │   │   │   │   ├── screens/           # Email, phone, username, code, password, delivery choice, status screens
│       │   │   │   │   └── components/        # Fields, buttons, entry scaffold, nav bar: shared by login, sign-up and MFA screens
│       │   │   │   └── signup/                # Embedded sign-up: domain/, data/ (SignupMenu, SignupErrorMapper, repository), di/,
│       │   │   │                              #   presentation/ (SignupContract, SignupReducer, step files, ViewModel, SignupHost, screens)
│       │   │   └── mfachallenge/              # MFA during embedded login. Public API sits at this level:
│       │   │       │                          #   MfaConfiguration, MfaStep, MfaError, MfaMessages, ResolvedMfaMessages, MfaScreens
│       │   │       ├── domain/                # MfaFactor, MfaRepository
│       │   │       ├── data/                  # MfaRepositoryImpl, MfaFactorMapper, MfaErrorMapper
│       │   │       └── presentation/          # MfaContract, MfaReducer, MfaEngine, MfaStepMapper, MfaHost, MfaForegroundEffect,
│       │   │                                  #   MfaMessagesResolver, screens/
│       │   ├── presentation/                  # My Account UI, plus UI shared by every feature
│       │   │   ├── navigation/                # AuthenticatorRoute, AuthenticatorSettingsNavigationHost
│       │   │   ├── viewmodel/                 # My Account ViewModels
│       │   │   ├── LoginHandler.kt            # mfaRecoveryHandler: Universal Login step-up for My Account
│       │   │   └── ui/
│       │   │       ├── mfa/                   # My Account screens (AuthenticatorSettingsComponent, list, enroll, OTP, QR, phone, email, recovery code)
│       │   │       ├── passkeys/              # Passkey enrollment (PasskeyViewModel, PasskeyEnableScreen)
│       │   │       ├── flow/                  # Flow pieces for embedded login, sign-up and MFA (FlowPrimaryButton, FlowStepLayout, FlowStatusScreens…)
│       │   │       ├── components/            # My Account components, skeleton/, toast/ (the one toast)
│       │   │       └── utils/                 # ObserveAsEvents, SecureWindow, StepTransition, UiUtils, Extensions
│       │   ├── theme/                         # Auth0Theme and the token classes
│       │   ├── helper/                        # DispatcherProviderImpl
│       │   └── utils/                         # Logger, CredentialManagerUtil (passkeys), SheetAnswer, ElapsedRealtimeSource, validation
│       ├── main/AndroidManifest.xml           # Empty on purpose (API-2)
│       ├── main/res/                          # values/strings.xml (the words of the embedded, MFA and toast screens, English only;
│       │                                      #   My Account still hard-codes some), drawables (ic_*, uc_*), the Inter font
│       └── test/java/com/auth0/universalcomponents/   # JVM unit tests, mirroring the main packages. Shared helpers: TestData.kt,
│                                              #   data/FakeRequestImpl.kt, data/embeddedauth/EmbeddedAuthFakes.kt
├── app/                                       # Sample app (com.auth0.android.sample); depends on project(":universal_components")
│   ├── build.gradle                           # Keeps project(":universal_components"): never commit a switch to the published AAR (SEC-9)
│   ├── scripts/                               # bootstrap.mjs: creates the tenant resources and writes strings.xml locally
│   ├── src/main/java/com/auth0/android/sample/  # MainActivity, ui/screens (EmbeddedLogin*, ThemeExamplesScreen, …), ui/viewmodels
│   └── src/main/res/values/strings.xml        # CLIENT_ID / DOMAIN placeholders: NEVER commit real values (SEC-9)
├── build.gradle                               # Root: detekt and Dokka wiring, Nexus publishing
├── settings.gradle                            # Modules :app and :universal_components
├── gradle.properties                          # Maven coordinates and POM metadata (licence, URLs)
├── config/detekt/detekt.yml                   # Shared detekt rules (maxIssues: 0), on top of detekt's defaults
├── gradle/                                    # libs.versions.toml, versioning.gradle, maven-publish.gradle, wrapper/
├── proguard/proguard-jetpack.pro              # Consumer rule for Credential Manager (shipped with the AAR)
├── .github/                                   # Workflows, composite actions, PULL_REQUEST_TEMPLATE.md, CODEOWNERS, dependabot.yml
├── .version                                   # The one version number, read by Gradle and by the release workflow
├── .shiprc                                    # Files the release tool bumps: .version and README.md
├── README.md                                  # Install, requirements, first setup
├── EXAMPLES.md                                # Every public feature with snippets, and "Flow Behaviour" (the behaviour apps rely on)
├── CHANGELOG.md                               # One entry per release, written in the release PR
├── LICENSE, NOTICE.md                         # Apache 2.0; third-party libraries and their versions
└── AGENTS.md                                  # This file
```

### 2.1 Where to look first

Paths are under `universal_components/src/main/java/com/auth0/universalcomponents/`; tests mirror them.

| Change | Read | Start in | Tests |
|---|---|---|---|
| Login screen or method | §12.1 | `feature/embedded/presentation/LoginFlowViewModel.kt`, `feature/embedded/data/repository/EmbeddedLoginRepositoryImpl.kt` | `LoginFlowViewModelTest`, `EmbeddedLoginRepositoryImplTest` |
| Sign-up | §12.2 | `feature/embedded/signup/presentation/SignupReducer.kt`, `feature/embedded/signup/data/mapper/SignupMenu.kt` | `SignupReducerTest`, `EmbeddedSignupRepositoryImplTest` |
| MFA factor or screen | §12.3 | `feature/mfachallenge/presentation/MfaReducer.kt`, `MfaEngine.kt`, `MfaStepMapper.kt` | `MfaReducerTest`, `MfaEngineTest`, `MfaStepMapperTest` |
| My Account | §12.4, §17 | `presentation/viewmodel/`, `domain/usecase/`, `data/repository/` | `MyAccountRepositoryImplTest`, `EnrollmentViewModelTest` (fixtures: `data/FakeRequestImpl.kt`, `TestData.kt`) |
| Passkeys | §12.1, §12.2, `CON-8`, `SEC-10` | `utils/CredentialManagerUtil.kt`, `utils/SheetAnswer.kt` | `CredentialManagerUtilTest` |
| Theme or token | §12.5, `UI-2` | `theme/` | `Auth0ThemeTokensTest` |
| Toast | §12.6 | `presentation/ui/components/toast/ToastPresenter.kt`, `ToastBehavior.kt` | `ToastPresenterTest`, `ToastBehaviorTest` |
| Words | `UI-5`, `API-7` | `universal_components/src/main/res/values/strings.xml` | `MfaMessagesTest` |
| Public API | §4 | the KDoc, EXAMPLES.md | `MfaStepTest`, `Auth0ThemeTokensTest`, `Auth0ToastMessageTest` |
| Logging or secrets | §8 | `utils/logging/Logger.kt` | the "… never prints …" tests |
| Wiring | §3.3 | `di/UniversalComponentsModule.kt` | — |
| Build, CI, release | §13, §14 | the `build.gradle` files, `gradle/`, `.github/` | — |

---

## 3. Architecture

### 3.1 Layers

Each feature has these layers. MFA has no `di/` (the login's factory builds its repository), and My Account's layers sit at the package root.

| Layer | Holds | May use | Must not use |
|---|---|---|---|
| `domain/` | Models, errors that name a problem, repository interfaces, use cases (My Account) | Kotlin, SDK value types (`Credentials`, `PhoneDeliveryMethod`, `Factor`, `AuthenticationMethod` and its subclasses, `CharacterType`), `Parcelable` for navigation arguments | Compose, `R`, `@StringRes`, `Context`, presentation types, words for the user |
| `data/` | Repository implementations and mappers | The SDK. This is the only layer that calls it and reads its answers (`NextAction`, exceptions, `error_description`) | Compose, presentation types |
| `presentation/` | ViewModels, reducers, the MFA engine, composables | Everything above | SDK calls. (One known exception: My Account's `LoginHandler.kt` calls Universal Login for step-up.) SDK value types such as `Credentials` are fine |
| `di/` | Factories | Everything | — |

### 3.2 Two generations of code

- **My Account** (`domain/`, `data/`, `presentation/`) is the older code. It uses use cases, one shared `Auth0Error`, `UiError`, hard-coded words in `UiUtils`, raw sizes and colours, and Material snackbars.
- **Embedded login, sign-up and MFA** (`feature/**`) are the current code. They use per-feature typed errors, the `EmbeddedAuthSteps` entry point, pure reducers (sign-up and MFA; the login is still a ViewModel state machine, [§3.5](#35-state-shapes)), theme tokens and string resources.
- **New code follows the current generation.** Don't copy My Account patterns into new code. Don't refactor My Account unless that is the task (`STY-2`). [§17](#17-known-gaps-and-drift) lists its known problems.

### 3.3 Dependency injection

DI is manual. There is no Hilt or Koin; don't add one (`STY-3`).

- `di/UniversalComponentsModule` builds everything. My Account screens call its `provide*ViewModelFactory()` functions inside `viewModel(factory = …)`.
- The embedded factories are `internal`:
  - `provideLoginFlowViewModelFactory(connection, preference, offersSignup, offersPasskey)` builds **one** `EmbeddedAuthSteps(EmbeddedAuthClient(account))` per login. Its repository and the MFA repository share it, so the first factor and MFA run on one SDK session.
  - `provideSignupViewModelFactory(connection, offersPasskey)` builds a sign-up's own client, lazily, the first time its ViewModel is created.
- Each `ViewModelProvider.Factory` creates one ViewModel class and throws `IllegalArgumentException` for any other.

### 3.4 How errors flow

**My Account:**

```text
SDK call ─► MyAccountRepositoryImpl: withErrorMapping(scope) { … }  ─► ErrorMapper.mapToAuth0Error ─► throws Auth0Error
        ─► use case: safeCall { … } ─► Result<T, Auth0Error> ─► ViewModel: UiError(error, onRetry) ─► ErrorHandler composable
```

**Embedded login, sign-up and MFA:**

```text
SDK request ─► EmbeddedAuthSteps.run ─► StepAnswer (Done / Next / Failed)
            ─► feature mapper ─► Result<T, LoginFailure | SignupFailure | MfaError>   (repositories throw only CancellationException)
            ─► ViewModel / reducer: decides which screen and where the error shows ─► presentation picks the words
```

`StepAnswer.Next` is the SDK's "another step is needed" (`EmbeddedAuthError.InsufficientAuthorization`). It is not a failure: it carries `actions`, a `reason` and the server's `description`.

### 3.5 State shapes

| Feature | Shape | Types |
|---|---|---|
| Login, first factor | A ViewModel state machine | `LoginIntent` ─► `LoginFlowViewModel.send` ─► `StateFlow<LoginState>`, plus `Flow<LoginEvent>` and `StateFlow<MfaResult?>` |
| Sign-up | MVI | `SignupIntent` / `SignupOutcome` ─► **pure** `SignupReducer` ─► `SignupUpdate(state, commands, effect)`. `SignupViewModel` shows the state, runs the commands and sends the effect |
| MFA | MVI | `MfaIntent` / `MfaOutcome` ─► **pure** `MfaReducer` ─► `MfaUpdate(state, commands, effect)`. `MfaEngine` is a plain class owned by `LoginFlowViewModel`; it runs the commands, and the ViewModel acts on the effect |
| My Account | ViewModel + `StateFlow` | A `*UiState` `StateFlow` per ViewModel. `EnrollmentViewModel` and `PasskeyViewModel` also send one-shot events on an unbuffered `Channel` |

New embedded flow logic follows the sign-up/MFA shape: a pure reducer, and a store that runs its commands. Moving the login onto that shape is planned as a PR of its own; that PR updates §3.2, §3.5 and §12.1 here. Don't half-port it inside an unrelated change.

### 3.6 Threading, lifecycle and process death

- `LoginFlowViewModel`, `SignupViewModel`, `MfaEngine`, `ToastPresenter` and `SecureWindow` are **confined to the main thread**. Their state is plain, not atomic, because one thread is what keeps it safe. Call them only from the main thread.
- Composables collect state with `collectAsStateWithLifecycle()`, and one-shot events with `ObserveAsEvents` (collects while STARTED, on `Dispatchers.Main.immediate`). Headless MFA publishing is the one exception: it collects for as long as it is composed, on purpose.
- There is **no `SavedStateHandle`**. A rotation keeps the ViewModel. If Android ends the process, the flow starts again from its first screen (EXAMPLES.md, "Flow Behaviour"). Typing on a screen is kept with `rememberSaveable`, except passwords and recovery codes (`SEC-6`, `SEC-7`). Typed one-time codes are saved too.
- ViewModel keys include every input whose change starts the flow again (`STA-5`).

---

## 4. Rules: public API and compatibility (API)

- **API-1. New declarations are `internal` (or `private`) unless an app must call them.**
  - The build has no `explicitApi()` mode, so choose by hand.
  - Many older My Account, data and domain types are public by accident ([§17.4](#174-public-by-accident)). Don't add to them.
  - Don't make an existing public declaration `internal` without following `API-2`.
- **API-2. A breaking change is announced. Treat these as breaking:**
  - removing or changing a public declaration;
  - changing a parameter's order, name or default;
  - removing, renaming or reordering an enum or sealed case, or adding one to a type whose KDoc doesn't carry the `else` line (`API-3`);
  - renaming or removing a string resource that apps override, or changing what its format arguments stand for (`API-7`);
  - changing a theme token's default value (`UI-2`);
  - changing the default behaviour of a public screen;
  - moving to an Auth0.Android or androidx.credentials version that changes a type in our public signatures. For example `Auth0`, `Credentials`, `APICredentials`, `BaseCredentialsManager`, `CredentialManager`; in the public-by-accident types ([§17.4](#174-public-by-accident)) `MyAccountAPIClient`, `Factor`, `AuthenticationMethod`; and `EmbeddedAuthException`, which `MfaError`'s KDoc tells apps to read from `cause`;
  - adding anything to the library's manifest (it is empty on purpose): a permission, an activity, service, receiver or provider, a `<queries>` or `<uses-feature>` entry, a placeholder;
  - adding, changing or removing a rule in `consumer-rules.pro` or `proguard/proguard-jetpack.pro`: they apply to every app that minifies;
  - raising what apps need: minSdk, compileSdk, the Java target, the Compose BOM, or any level in README "Requirements";
  - changing the namespace `com.auth0.universalcomponents` or the Maven coordinates.

  A breaking change needs the "Breaking change" box ticked in the PR, a line for the release notes, and a maintainer's agreement.
- **API-3. Public types grow without breaking callers:**
  - New fields on public classes go **last, with a default**.
  - Types with `@JvmOverloads` keep every shorter constructor, so a compiled app keeps working: the MFA models in `MfaStep.kt`, `MfaConfiguration`, `EmbeddedEntryConfiguration`, `EmbeddedEntryMessages`. For the data classes among them, `copy` and destructuring still need a recompile.
  - Public classes without it grow only source-compatibly: the theme data classes (`Auth0Color`, `Auth0Sizes`, …, `Auth0ThemeConfiguration`), `PasskeyConfiguration`, and the toast classes `Auth0ToastMessage` and `Auth0ToastStyle` (plain classes: their hand-written `copy` gets the new parameter too). When you add a field, add a "recompile" line to EXAMPLES.md; today its line names only `Auth0Color`, `Auth0Sizes` and `Auth0ThemeConfiguration`.
  - `TokenProvider` is the one interface apps implement: a new member needs a default implementation.
  - `EmbeddedEntryParts` may gain pieces, because a custom `EmbeddedEntryLayout` draws only the ones it knows. A new piece leaves the screen usable when a layout doesn't place it, and EXAMPLES.md says so.
  - New theme tokens are appended with a default.
  - A new enum or sealed case is allowed only on a type whose KDoc tells apps to give a `when` an `else` branch.
    - Today that is `MfaError`, `MfaFactorId`, `EmbeddedLoginPreference`, and `EmbeddedLoginScreen`'s `onMfaError`.
    - `MfaStep` has the line only in the plain comment at the top of `MfaStep.kt`, which Dokka drops.
    - These have no line yet: `MfaStep` (as KDoc), `MfaExit`, `MfaErrorHandling`, `PhoneDelivery`, `MfaResult`, `MfaPresentation`, `AuthenticatorListHeader`, `MfaFactorModel` and its sub-interfaces, `EmbeddedLoginSignup`, `EmbeddedLoginPasskey`, `EmbeddedEntryLogo`, `Auth0ToastIcon` and the toast enums. Add it when you touch one, before adding a case.
  - Tests pin this:
    - `MfaStepTest`: by reflection, the shortest constructor of seven MFA models, and `MfaConfiguration`'s two shortest forms. When you add a field to an `@JvmOverloads` type, add its shortest form there. (`PhoneChallengeModel`, `EmbeddedEntryConfiguration` and `EmbeddedEntryMessages` aren't in it yet; `MfaFactorStep` and `Row` can't be, because their value-class parameter mangles the constructor.)
    - `Auth0ThemeTokensTest` and `Auth0ToastMessageTest`: a set of sizes written before the new tokens still compiles and gets the defaults.
- **API-4. The shared model, error, configuration and callback names an app developer sees match ui-components-ios, up to each language's casing** (`Id` here, `ID` in Swift).
  - That covers types, model fields, callback names and message keys: `MfaStepStream`, `MfaResult`, `MfaPresentation`, `MfaFactorId`, `pendingRowId`, `resendAvailableIn`, `onMfaError`, `MfaErrorHandling`, `EmbeddedEntryConfiguration`, `EmbeddedLoginPreference`, `EmbeddedLoginSignup`, `EmbeddedLoginPasskey`, `onAccountCreated` and others.
  - Names that follow each platform's idiom differ on purpose and aren't renamed to match: `EmbeddedLoginScreen` / `EmbeddedSignupScreen` (iOS `…View`), `Auth0Toast` / `Auth0ToastHost` (iOS `Auth0ToastView`), and the theme types (iOS uses `Auth0*Tokens` protocols).
  - The MFA error type is `MfaError` on both platforms. A product spec, and a comment in the iOS `MfaError.swift`, say `MfaException`: ignore them. Don't rename it; `MfaException` would collide with the Auth0 SDK's naming.
- **API-5. The callback contracts hold:**
  - `onAuthenticated(credentials)` is called once, on the main thread. The library stores nothing; keeping the credentials is the app's job.
  - `onAccountCreated()` is called once, on the main thread, right after `onAuthenticated` returned, and only for an account the user just created. It is not called when the server signed an existing user in, or when `onAuthenticated` threw.
  - The library never catches what an app's callback throws; EXAMPLES.md tells apps the exception is theirs. Don't wrap `onAuthenticated` in a try/catch.
  - The callbacks are delivered by an `ObserveAsEvents` collector, so they run while the screen is STARTED.
  - `onAccountCreated` is the **last** parameter, so a trailing lambda binds to it.
  - Keep the KDoc saying all of this. Today only `onAccountCreated`'s KDoc says it in full; `onAuthenticated`'s doesn't say "main thread", "once" (login) or "not caught". Add it when you touch those screens.
- **API-6. Public configuration objects that hold composable lambdas have no `equals`** (`EmbeddedEntryConfiguration`, `MfaConfiguration`, `MfaScreens`).
  - Their KDoc tells apps to build them once (`remember` or a constant).
  - `EmbeddedEntryConfiguration` has that line. `MfaConfiguration` and `MfaScreens` don't yet (EXAMPLES.md does say it); add it when you touch them.
- **API-7. String resource names that apps override are public API.**
  - Promised to apps: every name with the `embedded_entry_*` or `auth0_mfa_*` prefix, and every other name EXAMPLES.md or public KDoc tells apps to declare. Today those are `embedded_signup_toast_*`, `embedded_signup_code_title_*`, `embedded_signup_code_label_*`, `embedded_login_code_title` and `embedded_login_code_label`.
  - Renaming or removing one, or changing what its `%1$s` / `%1$d` stands for, is breaking.
  - Other names (`embedded_login_*`, `embedded_signup_*`, `auth0_toast_*`, My Account's) are not promised. Android lets an app override them anyway, so don't reuse a name for different words.
- **API-8. `MfaError` writes out `toString` for each case**, because R8 shortens class names. A new case writes its own and prints no server words or device name.
- **API-9. Public KDoc is the user documentation** (Dokka). Review checks it; detekt doesn't (`UndocumentedPublic*` rules are off). Every new public declaration gets KDoc that says:
  - what the app gets;
  - each default;
  - when each callback fires and on which thread;
  - the `else` branch line, if the type may grow.

---

## 5. Rules: layering (LAY)

- **LAY-1. `domain/` holds no UI.** That means no Compose, `R`, `@StringRes`, `Context` or presentation types. Errors name the problem; the presentation layer picks the words (`EmbeddedLoginError.text()`, `SignupError.text()`, `MfaMessagesResolver`).
- **LAY-2. In the embedded flows, only `data/` reads the SDK's answers (`NextAction`, its exceptions, `error_description`).** SDK value types may reach presentation (§3.1): for example My Account's `AuthenticationMethod`, read in `presentation/ui/utils/Extensions.kt`.
  - Shared entry point: `data/embeddedauth/` (`EmbeddedAuthSteps`, `StepAnswer`, `ServerDescription.kt`) turns SDK results into `StepAnswer`.
  - Login: `EmbeddedLoginRepositoryImpl`, `EmbeddedLoginErrorMapper`, `NextActionMapper`.
  - Sign-up:
    - `SignupMenu.kt` is the only file that looks inside a sign-up `NextAction` to build the menu (`EmbeddedSignupRepositoryImpl` also imports the type);
    - `SignupErrorMapper.kt` is the only sign-up file that interprets `error_description`;
    - `EmbeddedSignupRepositoryImpl` reads SDK reasons and error types.
  - MFA: `MfaRepositoryImpl`, `MfaFactorMapper`, `MfaErrorMapper`.
- **LAY-3. Only `UniversalComponentsModule` constructs an `EmbeddedAuthClient`.** Every embedded SDK call goes through `EmbeddedAuthSteps.run` (`CON-1`).
- **LAY-4. The login owns MFA. MFA never knows the login.**
  - `LoginFlowViewModel` builds a new `MfaEngine(MfaReducer(factors), mfaRepository, hostScope = viewModelScope, onEffect = …)` for each visit and acts on its effects.
  - MFA's engine, reducer, contract, repository and domain never import `feature.embedded`. Only the MFA screens may reuse the login's field components from `feature/embedded/presentation/components/`.
  - The login may call MFA's `toMfaFactors()`: its repository does when the first factor ends in `MfaRequired`, and `MfaRepositoryImpl` does for each later round.
- **LAY-5. Sign-up never touches the login's session, ViewModel, repository or state.**
  - It has its own SDK client (`EmbeddedSignupRepositoryImpl`: "must not touch the login's").
  - It may draw with the login's screens, components and constants (`CodeCooldown.DEFAULT_WAIT`, `SERVER_ERROR_STATUS`, `EMAIL_PATTERN`, `LocalEmbeddedEntry`, `resendTitleRes`), with `answerSheet`, with MFA's `forDisplay` and `NO_CONTEXTUAL_ALTERNATES`, and with My Account's `Country` and country picker.
- **LAY-6. Screens only draw.**
  - What a tap means belongs to the ViewModel or the reducer.
  - The ViewModel or reducer decides every business hand-off (signing in, starting or ending MFA, creating an account) and records it in state. `LoginRenderingHost`: "It only draws: moving into and out of MFA is the ViewModel's."
  - Hosts draw and forward. They own the one `BackHandler`, the sheet launch, `SecureWindow` for a new recovery code, and the delivery of the app's callbacks. `PasswordField` secures the window itself while a password shows as text (`SEC-6`). Don't put a rule in a composable.
  - ViewModels, reducers and `MfaEngine` hold no `Context`, `Activity` or `Resources`. The host passes what a call needs: the Activity for a sheet, words through `getString` (`CON-8`, `LAY-1`).
  - A decision is made once, in state, and not repeated in the UI.
- **LAY-7. Every `MyAccountAPIClient` comes from `MyAccountProvider.getMyAccount(token)`.**
  - It sets the library's user agent for telemetry: `Auth0.UniversalComponents.Android` with `BuildConfig.VERSION_NAME`, which comes from `.version`.
  - **NEVER** construct `MyAccountAPIClient` anywhere else. Nothing but review enforces this (there is no lint or architecture test).
  - `MyAccountProviderTest` pins the name, and that the app's own user agent is restored.
- **LAY-8. Shared UI lives in one place each. Reuse it; don't fork it:**
  - `presentation/ui/flow/`: flow buttons, step layout, header, loading, error and status screens, `flowSurface`;
  - `feature/embedded/presentation/components/`: fields, nav bar, entry scaffold, alternatives;
  - `feature/embedded/presentation/screens/`: the login's email, phone, code, delivery and success screens, which sign-up reuses;
  - `presentation/ui/mfa/phone/`: `Country` and the country picker;
  - `presentation/ui/components/toast/`: the one toast;
  - `presentation/ui/utils/`: `stepTransition`, `overlayTransition`, `SecureWindow`, `ObserveAsEvents`;
  - `utils/`: `ElapsedRealtimeSource`, `answerSheet` (`SheetAnswer.kt`), `logging/Logger`.
  - `utils/CredentialManagerUtil.kt` (`getPasskey`, `createPasskey`) is the only way the embedded flows reach Credential Manager. Reducers and ViewModels see `PasskeySignIn` and `PasskeyCreation` values.

Enforcement: no architecture test covers these rules (the iOS repo has `ArchitectureTests`). Review is the check: grep the imports of every file you add, and run the quick checks in [§15.4](#154-quick-checks).

---

## 6. Rules: concurrency and cancellation (CON)

- **CON-1. Every embedded SDK call goes through `EmbeddedAuthSteps.run`.**
  - It holds a `Mutex`, runs the step in `withContext(NonCancellable)`, then calls `ensureActive()`.
  - There is one instance per sign-in session: the login and MFA share one, and a sign-up has its own.
  - **NEVER** call `EmbeddedAuthClient` outside it, and never make a second instance for a session that already has one.
- **CON-2. One request at a time is enforced in one place per layer:**
  - **SDK:** `EmbeddedAuthSteps`, because the client keeps the session inside itself and every answer changes it.
  - **Login and sign-up repositories:** a `Mutex` named `oneAtATime`, held from the first SDK step of a public call to its last. **A public repository function never calls another** (the lock isn't reentrant).
  - **MFA repository:** no lock. Each of its functions is one SDK step, and the engine's `request` lane orders them.
  - **ViewModel or reducer:** a second tap while a request is in flight is **dropped, not queued**.
  - **MFA engine:** every send, verify and confirm goes through one `request` lane. The push check runs on its own, and the lane waits for it:
    - a call waits for a push check in flight to be answered first;
    - a new call replaces the one before it: if that one was still waiting, it never goes out; if it was already out, only its answer is dropped;
    - a call still waiting when its screen is left (the list, a new round, the end of MFA) is cancelled and never goes out. This matters most for a recovery code, which must not be used up for a screen nobody sees.
- **CON-3. `CancellationException` is never swallowed.**
  - A catch rethrows it first, or rethrows it from its handler. `runCatching { … }` catches cancellation too, so its `getOrElse` must rethrow it. (The first step of `createPasskey`, `passkeyCreationRequest`, can't suspend, so it has no cancellation check.)
  - The two generic catch-alls are `EmbeddedAuthSteps.answerOf` (SDK steps; catches `Exception`) and `withErrorMapping` (My Account; catches `Throwable`). They carry the two `@Suppress("TooGenericExceptionCaught")`.
  - The other catches are narrow, or turn a system sheet's failure into a value:
    - `safeCall` catches `Auth0Error` only;
    - `getPasskey` and `createPasskey` (`CredentialManagerUtil`) turn any `Exception` except cancellation into a `PasskeySignIn` or `PasskeyCreation`, and rethrow an `Error`;
    - `answerSheet` answers on cancellation, then rethrows;
    - a few My Account and utility catches (`PasskeyViewModel`, `QREnrollmentScreen`, `DateUtil`).
  - **Don't add another catch boundary.**
  - Embedded repositories return failures as values, and throw nothing but cancellation.
  - Embedded ViewModels, reducers and the MFA engine catch nothing.
- **CON-4. A started embedded SDK call always finishes. Leaving only stops its answer from being heard.**
  - Answers that arrive for a screen the user has left are dropped. MFA's few exceptions are in [§12.3](#123-mfa-challenge).
  - After `MfaEngine.stop()`, everything is dropped.
- **CON-5. The main-thread types in [§3.6](#36-threading-lifecycle-and-process-death) are called only on the main thread.**
- **CON-6. A wait the user sees is measured on a `TimeSource`, never by counting ticks.**
  - `ElapsedRealtimeSource` (`SystemClock.elapsedRealtime`) keeps counting while the device sleeps.
  - The login stores a deadline (`CodeCooldown`), and each one-second tick reads it again.
  - MFA and sign-up store a number of seconds. Each one-second tick subtracts the time measured on the `TimeSource` since it was scheduled (rounded to the nearest second, at least 1).
  - Either way, a frozen app catches up.
  - Tests use virtual time (`TST-7`).
- **CON-7. Server-sent timing is clamped:**
  - **MFA push poll:** the server's `pollInMs`, kept between 1 and 60 s (`CHECK_MS_RANGE`).
    - The reducer falls back to 2 s if it gets none (`DEFAULT_CHECK_MS`). In practice the SDK drops a push offer that has none.
    - A later check with no value keeps the last wait.
    - A "slow down" answer waits the longer of the server's value and the last wait plus 2 s (`SLOW_DOWN_STEP_MS`).
  - **Resend waits:** always the client's own 60 s.
- **CON-8. In embedded login and sign-up, the passkey system sheet must be started through `answerSheet`, in a coroutine launched with `CoroutineStart.UNDISPATCHED`, so it always answers, even when the screen leaves first.**
  - The ViewModel never holds an `Activity`; the host passes the current one.
  - The sheet must not hold the event collector, so it is launched and not awaited.
  - Sign-up does this (`SignupHost.kt`). The login does not yet (`LoginRenderingHost.kt` uses a plain `launch`) ([§17.1](#171-behaviour-and-correctness)).
  - My Account's passkey enrollment (`createCredential`) does not go through `answerSheet`.

---

## 7. Rules: state, events and errors (STA, ERR)

- **STA-1. Situations that can't happen together are one sealed type, one case per screen:**
  - no flag that can be derived from the state;
  - no impossible combination;
  - no placeholder value;
  - errors live in the state.
- **STA-2. Every intent is checked against the current state, and dropped when it doesn't belong.** Examples: a tap on a button that was just replaced, a second tap while busy, a sheet answer nothing is waiting for. KDoc says this as "Counts only on/while …"; keep that wording true.
- **STA-3. Events are for what happens once; state is for what must survive a redraw.**
  - In embedded code, one-shot outcomes are events or effects on `Channel(Channel.BUFFERED).receiveAsFlow()` (`LoginFlowViewModel`, `SignupViewModel`), collected with `ObserveAsEvents`. A rotation never repeats them.
  - MFA has no channel: the engine calls `onEffect`, and the login records the ending in `finishMfa`.
  - My Account uses unbuffered `Channel()`s ([§12.4](#124-my-account)). Don't copy them.
  - What a redrawn app must still read is a `StateFlow`, such as `LoginFlowViewModel.mfaResult`.
  - Each ending is recorded in **one** place (`finishMfa`), and its event is derived from there.
- **STA-4. Every new type, flag, lambda or state must answer "why does this exist?"**
  - Reuse an existing state or type. Add a new one only if the PR says why. Fewer concepts wins.
  - Names are precise and conventional. For example, a `Reducer` handles outcomes as well as intents.
  - Keep the PR description in step with the names.
- **STA-5. A ViewModel's key includes every input whose change starts the flow again:** `"embedded-login:$connection:$preference:$signup:$passkey"`, `"embedded-login-signup:$connection:$passkey"`, `"embedded-signup:$connection:$passkey"`.
  - No key tricks, such as attempt counters.
  - Factories are `remember`ed, so a recomposition doesn't build an SDK client. (The login's factory still builds its client as soon as it is created: [§17.5](#175-code-health).)
- **ERR-1. Follow the SDK; don't re-model it.**
  - A failure the SDK reports stays a failure (`StepAnswer.Failed`).
  - "Another step is needed" (`InsufficientAuthorization`, which the SDK throws as an exception) is `StepAnswer.Next`, a continuation, never a failure.
  - The repositories then read the continuation's reason. Most reasons become typed errors: a wrong code, a wrong password or a refused passkey (`settle`, `toSignupFailure`, `MfaRepositoryImpl`). The one continuation that is not an error to the user is the hand-over to MFA: the login repository reports it as `EmbeddedLoginError.MfaRequired(factors)` (`secondFactor`), so the login can start MFA.
  - Use the SDK's defaults and the repo's existing types:
    - embedded code: `StepAnswer`, and `Result<T, LoginFailure | SignupFailure | MfaError>`;
    - My Account: `Auth0Error`, `Result`, `safeCall` and `withErrorMapping`.
- **ERR-2. Keep the cause.**
  - `Auth0Error.cause` is never null. `LoginFailure.cause` and `SignupFailure.cause` are null when no exception is behind them: a check the library makes itself, or a server answer that came as a continuation (a wrong code or password, a refused passkey).
  - A failure's cause is logged at the place its feature names: `LoginFlowViewModel.failed` and `passkeyFailed` (a system passkey exception follows `SEC-1`), `EmbeddedSignupRepositoryImpl.failed` and `openSignup`, and the `MfaEngine` failure log.
  - What gets logged: the login doesn't log inline errors the user can fix (a wrong code or password, a rate limit). Sign-up logs every failed step, fixable ones too. MFA logs every failed request.
  - A few repository warnings add context to a failure (`EmbeddedLoginRepositoryImpl`, `MfaRepositoryImpl.unexpected`). Don't add another log of the same failure.
  - Everything logged follows `SEC-1`.
- **ERR-3. In embedded login, sign-up and MFA, no SDK or developer text reaches the user.**
  - An unmapped error becomes a typed "unknown" with generic words.
  - The only server words ever shown are those listed in `SEC-5`.
  - My Account's older `ErrorHandler` doesn't follow this yet ([§12.4](#124-my-account)).
- **ERR-4. The screen an error appears on, and where "Try again" leads, are behaviour.** They follow the tables in [§12](#12-feature-guides) and EXAMPLES.md "Flow Behaviour", which match the iOS app. Changing either is a behaviour change (`PAR-1`, `PAR-3`).
- **ERR-5. Retry what failed: check again, don't send again.**
  - A code or password check that got no answer can be submitted again.
  - A push check retries quietly, without a second push.
  - A request that may have reached the server and created something is **NEVER** sent again:
    - a login passkey that lost its connection (the next tap gets a new challenge);
    - a sign-up account creation with a passkey that lost its connection (the sign-up ends).
  - Deliberate: a sign-up account creation *without* a passkey that lost its connection offers "Try again", which sends it again (EXAMPLES.md documents it).
  - The last step of a sign-in or sign-up is special: once the server issues the code, the SDK has already cleared its session. A lost connection or 5xx on the token exchange that follows leaves nothing to retry on, and the flow ends ([§17.1](#171-behaviour-and-correctness)).

---

## 8. Rules: security and privacy (SEC)

- **SEC-1. All logging goes through `utils/logging/Logger`.** Never use `android.util.Log`, `println` or `printStackTrace`.
  - **NEVER** log tokens, codes, passwords, recovery codes, passkey requests or responses, credentials, session values, or personal data (email, phone, name, device name).
  - **Treat every log level as visible in apps' release builds.** `consumer-rules.pro` has a rule meant to strip `Logger.d/i/v`; don't rely on it. Stripping also needs the app's R8 optimization on.
  - The message passed to any level must be safe, and so must anything it prints: `${failure.error}` prints the error's fields.
  - A throwable may carry the server's `error_description`. Pass one only at the places `ERR-2` names. (`QREnrollmentScreen` passes a ZXing `WriterException`, which carries no server words.)
  - Never log a passkey request or response, or a system exception that may repeat one. Log its class name, as sign-up does.
  - The library never turns on the SDK's HTTP logging (`DefaultClient(enableLogging = …)`): it logs every request body, codes and passwords included. Apps must not turn it on in a release build for the `Auth0` they pass to `initialize`. The sample app turns it on in every build (`MainActivity.kt`); don't copy that into README or EXAMPLES snippets.
- **SEC-2. Any type that holds a secret or personal data overrides `toString` to leave it out, and a test proves it.**
  - Overridden today:
    - login: `LoginIntent.SubmitPassword`, `PhoneCodeChoice`, `CodeSent`;
    - sign-up: `SignupIdentifier`, `SignupChallenge`, `SignupPasskeyOffer`, `PasswordRequest`, `SubmitCode`, `SubmitPassword`, `Verify`, `CreateAccount`, `CreateAccountWithPasskey`, `SignupEffect.SignedIn`, `SignupEffect.AccountCreated`, `SignupEffect.ShowPasskeySheet`, `SignupOutcome.AccountCreated`;
    - MFA: `SubmitCode`, `VerifyCode`, `RecoveryCodeRotated`, `SaveRecoveryCode`, `CodeStatus.Rotated`, `RecoveryCodeChallengeModel`;
    - passkeys: `PasskeySignIn.Signed`, `PasskeyCreation.Created`.
  - Overridden but not yet tested (`TST-8`): `PhoneCodeChoice`, `CodeSent`, `MfaIntent.SubmitCode`, `MfaCommand.VerifyCode`, `SignupEffect.SignedIn`, `SignupEffect.AccountCreated`, `SignupOutcome.AccountCreated`.
  - `MfaCommand.VerifyCode` and `MfaState.SaveRecoveryCode` hide the code but still print their factor or round.
  - **Don't log states, intents, events, commands, outcomes or models.** Many still print what they hold with a default `toString`.
- **SEC-3. Never reveal whether an account exists:**
  - A wrong password and an unknown account read the same (`InvalidPassword`).
  - A username with no password step reads as a wrong password.
  - A sign-up that finds an existing account signs that user in through `onAuthenticated`, with no "account exists" screen.
- **SEC-4. Show only the masked identifiers the server sent.**
  - When the server hides all of it, the login and sign-up show what the user typed.
  - MFA's default phone-code description names at most the last four digits the server shows, and uses generic words when it hides them all. The list row shows the number exactly as the server masked it.
- **SEC-5. Server words are shown only here:**
  - **Login:** the server's own `error_description` for unclassified `AccessDenied` or `Unknown` errors that don't carry an SDK-made code (`serverDescription`), shown whole; and the words of a refused username (only for `InvalidRequest` while identifying; the library can't tell what the server says).
  - **MFA:** `MfaError.Unexpected.serverMessage`. The standard error screen cuts it to 200 characters. A replaced or headless screen gets the whole text and must cut it too.
  - **Sign-up:** never.
  - `StepAnswer.Next.description` is compared with known server tokens and phrases only, and never shown.
- **SEC-6. A typed password lives only in memory:**
  - Each flow keeps it in its ViewModel's `typedPassword` (`mutableStateOf`): `LoginFlowViewModel` and `SignupViewModel`. Never `rememberSaveable` or saved state.
  - Sign-up also holds it, in memory, inside `PasswordRequest` while the account request is out, and in `SignupRetry.ResendPassword` on the lost-connection error screen (so `keepsPassword` includes that state). It goes when that state is left.
  - It is never trimmed.
  - The login clears it on every way out: rejection, a rate-limited check, failure, MFA starting, signing in, leaving the screen. A rate limit on another request from the password screen (such as "Email me a code") keeps it, because the user stays there.
  - Sign-up clears it on every state that doesn't keep it (`keepsPassword`).
  - "Show password" hides again on `ON_PAUSE` and when a request starts.
  - The window is secured (`SecureWindow`, `FLAG_SECURE`) while the password shows as text.
  - `SecureWindow` secures the Activity's window only. A Dialog or bottom sheet that hosts the screen has its own window, which the app must secure.
- **SEC-7. Recovery codes are secrets:**
  - A typed recovery code lives only in `remember`.
  - While MFA shows a new recovery code, the window is secured, headless apps included.
  - Copying it uses a sensitive clip that is taken back after 2 minutes, while the app's process is alive.
  - Typed one-time codes (email, phone, authenticator app) are kept with `rememberSaveable`, so they survive a rotation; they are short-lived and not treated as secrets here.
- **SEC-8. The library stores no credentials.**
  - Embedded features never touch a `CredentialsManager` or any storage.
  - `TokenManager` caches My Account API credentials in memory only, for the life of the process.
  - My Account reads tokens through the app's `TokenProvider`. `DefaultTokenProvider` hands that to the app's own credentials manager, which is the app's storage.
- **SEC-9. NEVER commit real tenant values or secrets:**
  - `app/src/main/res/values/strings.xml` keeps its placeholders: `com_auth0_client_id` = `CLIENT_ID` and `com_auth0_domain` = `DOMAIN`. The bootstrap script writes real values locally. Keep them out of every commit (stage files by name); don't discard a developer's local values unless they ask.
  - `app/build.gradle` and `gradle/libs.versions.toml` keep the sample on `project(":universal_components")`. Never stage a local switch to the published artifact.
  - `local.properties` stays untracked.
  - Tests use made-up fixtures (`TestData.kt`, `EmbeddedAuthFakes.kt`).
- **SEC-10. Passkeys are off unless the app turns them on** with `EmbeddedLoginPasskey.Offered`.
  - When off, the login doesn't tell the server it can use a passkey (no `VERIFY_PASSKEY`).
  - When off, sign-up never reads the passkey offer. It still reads whether the server requires one, so it can say "Sign-up isn't available".
  - Sign-up offers a passkey only when the server's offer lists ES256 (COSE -7). An offer without ES256 counts as no offer. The offer goes to Credential Manager as the server sent it.
  - My Account passkeys are set up through `PasskeyConfiguration` in `initialize`.
- **SEC-11. Security problems are reported through Auth0's [Responsible Disclosure Program](https://auth0.com/whitehat),** never in public issues, PRs or this file.

---

## 9. Rules: UI (UI)

UI-3 and UI-4 apply to embedded login, sign-up and MFA. My Account screens are older and don't follow them yet ([§17](#17-known-gaps-and-drift)). UI is Jetpack Compose only: no `res/layout`, no Fragments.

- **UI-1. Embedded login, sign-up and MFA screens take every colour, font, spacing, size, shape and logo from `Auth0Theme`:** `Auth0Theme.colors`, `.typography`, `.dimensions`, `.sizes`, `.shapes`, `.brand`.
  - Don't write `Color(…)`, `.sp` or a bare `.dp` value in a screen. A sum of tokens (`spacingXl + spacingXxs`) counts as tokens. Font weight and family overrides fall under the same rule.
  - For a one-off size, build it from existing tokens (a sum, or `heightIn(min = …)`). If that can't be done, ask a maintainer. Don't add a literal, and don't add a token for it (`UI-2`).
  - The literals that remain are listed in [§17.5](#175-code-health). Don't add to them.
- **UI-2. Changing theme tokens:**
  - **NEVER change an existing token's default.** Every screen that uses it, in every app, would shift, and no screenshot test would catch it.
  - A new token is added only when a design deliberately differs, never for a one-off number. It goes **after** the existing fields, **with a default** and with KDoc.
  - Remember that a screen reading a new token stops following an app's custom value for the old one.
  - Heights follow the library's own `Auth0Sizes` defaults, even where a design file says otherwise: `buttonHeight` 56; the embedded text field uses `codeContainerHeight` 56; code boxes use `otpFieldWidth` 52 and a fixed aspect ratio. `otpFieldHeight` (60) is read only by My Account.
- **UI-3. Progress shows on the control that sent the request, and the screen stays as it is:**
  - Use `FlowPrimaryButton(isLoading = …)`, `LoginAlternativeButton(isLoading = …)`, `FlowTextButton(isLoading = …)` or `FlowLinkButton`.
  - On a screen with several actions, only the tapped one spins.
  - A new MFA code screen goes in `MfaStandardScreens.kt` and reuses its private `MfaCodeEntry`; Verify spins from `model.isVerifying`.
  - **Full-screen loading is only for:**
    - the first load;
    - creating the account (`SignupState.Creating`);
    - waiting for the app after `NoEligibleFactors`;
    - MFA sending the only factor of the first round (`!round.showsList`);
    - sign-up resending a password after a lost connection.
  - The push-approval spinner (`PushWaiting`) is a waiting screen the design asks for, not a loading screen.
- **UI-4. While a request is in flight:**
  - The code, password, recovery-code and sign-up fields stay enabled (a disabled field loses focus) but ignore what is typed.
  - The login's one email, phone or username field is turned off while its request runs.
  - The other actions are locked, not hidden (MFA's Resend doesn't follow this yet: [§17.1](#171-behaviour-and-correctness)).
  - On the login and sign-up screens, Back is ignored (the request finishes first) and the top-bar arrow is disabled.
  - In MFA the arrow stays active, and the reducer drops the tap. Back follows [§12.3](#123-mfa-challenge): it is ignored only while a push or code is being sent again, a code is being checked, or the new recovery code is being confirmed.
- **UI-5. Every word a user sees is a string resource** in `universal_components/src/main/res/values/strings.xml`.
  - Prefixes: `embedded_login_*`, `embedded_entry_*`, `embedded_signup_*`, `auth0_mfa_*`, `auth0_toast_*`.
  - Embedded screens also reuse four unprefixed My Account strings: `phone_number_label`, `phone_number_placeholder`, `select_country`, `try_again`. Don't add more.
  - **Every new resource is prefixed.** An app's resource with the same name replaces the library's, and the library's can replace the app's. New strings use a prefix above; new drawables use `uc_`. No new generic names such as `search`, `loading` or `ic_email` ([§17.5](#175-code-health) lists the old ones).
  - There are no translations yet (English only).
  - Copy is the same as the iOS app's (`PAR-1`).
  - Words an app can replace are read with `getString(id)` without format arguments, so a `%` in the app's word can't throw.
  - A new string that only a screen reader hears gets a comment above it saying so, as `embedded_signup_continue_without_password_action` does. Older ones don't have it yet.
- **UI-6. There is one toast** (`Auth0Toast`, `Auth0ToastHost`). Don't write another, and follow [§12.6](#126-toast).
- **UI-7. Screens change with `stepTransition(isForward)`** (280 ms, EaseInOut).
  - The code and password screens of one person cross-fade instead.
  - Sign-up sliding over the login uses `overlayTransition(opening)`.
  - A `transitionIdentity` per screen makes sure a change of data alone doesn't animate.
- **UI-8. Compose basics:**
  - Collect with `collectAsStateWithLifecycle()`.
  - Mark `@Immutable` a public type that a composable takes as a parameter and whose fields don't change, as `MfaConfiguration` and `EmbeddedEntryConfiguration` are. Older token and builder types rely on the compiler's inference.
  - Create an `Auth0ToastMessage`, or any object meant as "one new thing", when something happens, in an event handler. If it must come back from saved state, build it in a `remember` keyed on the event, as `SignupHost` does (`remember(verifiedKind, verifiedCount)`). Never build one bare in the body of a composable.
  - Remember lambdas and configuration that would otherwise be new on every recomposition.
  - A screen with two inputs lets only one ask for focus when it appears (`requestFocusOnAppear`).
  - A public full-screen composable applies `Auth0Theme(themeConfiguration)` itself. A public building block that reads tokens (`Auth0Toast`, `Auth0ToastHost`) says in its KDoc and its EXAMPLES snippet that it needs `Auth0Theme` above it: `LocalAuth0Theme` throws otherwise. (The toast's KDoc and snippets don't say it yet: [§17.3](#173-docs-and-kdoc-that-are-not-true).)
- **UI-9. Keep the accessibility that exists:**
  - polite live regions for inline errors;
  - headings;
  - `selectableGroup` and radio roles for delivery choices;
  - `heightIn(min = …)` rather than fixed heights for new controls (`LoginAlternativeButton`, `LoginNavigationBar` and `LoginIdentifierRow` still use a fixed height);
  - 48 dp touch targets;
  - content descriptions from strings.

  Every new interactive element, and every icon that carries meaning, gets a content description from a string resource (a purely decorative icon sets `contentDescription = null`), a 48 dp target, and text from `Auth0Theme.typography` (in `sp`, so font scale works). A full accessibility pass is planned separately. Don't widen a PR's scope for it, and don't remove what exists.

---

## 10. Rules: parity, scope, style and docs (PAR, STY, DOC)

### 10.1 Parity with iOS

- **PAR-1. What a user or an app developer sees behaves the same as [ui-components-ios](https://github.com/auth0/ui-components-ios):**
  - the order of screens and methods;
  - which errors show inline and which full screen;
  - where "Try again" leads;
  - the copy;
  - the public names (`API-4`).
- **PAR-2. Inside the library, use the idiomatic Android/Jetpack pattern:** unidirectional data flow, ViewModels, state holders, plain Kotlin types.
  - Don't port iOS shapes: coordinators, routers, "interactors", protocol wrappers, always-equal action wrappers.
  - If you propose an iOS shape, give an Android reason for it.
  - Test for "is this an iOS-ism?": is it a type or name an app developer sees? If so, match iOS. Otherwise use the Kotlin/Compose idiom.
  - Known deliberate differences inside the library:
    - On iOS a new MFA factor never edits the engine. Here `MfaReducer` knows the factor kinds, so a new factor edits it, and `MfaEngine` too when the factor needs a new command ([§12.3](#123-mfa-challenge)).
    - The login owns MFA here (`LAY-4`), and sign-up may reuse two MFA display helpers (`LAY-5`); iOS keeps both blind to MFA.
    - When no token fits, iOS adds one; here, ask a maintainer (`UI-1`, `UI-2`).
- **PAR-3. A user-facing fix or improvement that iOS doesn't have is not made on Android alone,** even a valid bug fix asked for in review.
  - Raise it for both platforms, and reply that it is kept for parity.
  - A deliberate difference is listed in the PR description and agreed with a maintainer.
- **PAR-4. Plan Android first.** Plan from the requirement and the Android code. Then compare with the iOS PR or design, as a table of gaps, Android-better practices (with a reason) and deliberate differences.
- **PAR-5. Don't write "iOS" in code comments, KDoc, strings or commit messages.**
  - Describe the behaviour itself.
  - In a PR description or a review reply, name the other platform only in the deliberate-differences line (`PAR-3`), the parity table (`PAR-4`), or a reply that keeps a change for parity (`PAR-3`).
  - This file is the other exception.

### 10.2 Scope and style

- **STY-1. Lean code.**
  - Reuse what exists (states, types, screens, helpers) before adding.
  - No speculative abstractions.
  - Keep a PR to its feature. An unrelated layout fix or refactor gets its own PR.
- **STY-2. Don't refactor, rename or "tidy" code outside the task,** and don't fix items from [§17](#17-known-gaps-and-drift) in passing. Each is its own PR (and `PAR-3` applies to behaviour).
- **STY-3. No new dependency, Gradle plugin, CI step or tool** (for example API dump/validators, Robolectric, Turbine, a DI framework, a detekt or lint baseline) unless a maintainer asks. Suggest it in one line instead.
- **STY-4. detekt reports nothing (`maxIssues: 0`), and you fit its rules by refactoring:**
  - **NEVER** add `@Suppress`, `@SuppressLint` or `tools:ignore`, a baseline, or a raised threshold in `config/detekt/detekt.yml` to get past a check.
  - The one exception: a new ViewModel factory's `create` carries `@Suppress("UNCHECKED_CAST")`, as the six existing ones do (`§3.3`).
  - Make room with small, behaviour-neutral moves (a top-level private function, inlining a one-use helper), and say in the PR which existing code moved.
  - The limits, and which fail **at** the number, are in [§13](#13-build-and-verify). `TooManyFunctions: 30` means at most 29.
  - detekt scans `src/test` as well as `src/main`.
  - **There is no baseline file** (detekt or lint). Don't add one.
  - The existing suppressions, all narrow (don't add another):
    - `UNCHECKED_CAST` in the six ViewModel factories (and one in the test `FakeRequestImpl.kt`);
    - `TooGenericExceptionCaught` at the two catch-alls (`EmbeddedAuthSteps`, `withErrorMapping`);
    - `LongParameterList` (3) in `ResolvedMfaMessages`, one word per line of a screen;
    - `UnusedParameter` on `MfaLoadingScreen`, whose `model` only matches the other screens.
    - The last two predate the NEVER above and are kept as they are.
- **STY-5. Code style:**
  - Kotlin official style, 4-space indents, ordered imports, no wildcard imports.
  - Code and KDoc lines up to 140 characters in main code. (detekt also lets through a longer line whose last word is a URL, a markdown link or a `[reference]`; don't rely on it.)
  - Composables use PascalCase.
  - New code uses trailing commas in multi-line parameter and argument lists, and named arguments when a call passes several values. No tool checks trailing commas, so review does.
- **STY-6. Comments explain why, briefly:**
  - one short KDoc line per new internal type; public ones follow `API-9`;
  - an inline comment only where the reason isn't obvious;
  - no comment restating the code.

  A KDoc that is no longer true is a bug: fix it in the PR that makes it untrue.
- **STY-7. Naming:**
  - repositories are `XRepository` and `XRepositoryImpl`; ViewModels `XViewModel` with `XViewModelFactory`;
  - My Account use cases are `VerbNounUseCase`; screens `XScreen`;
  - a pure rules file for one sign-up step is `XStep.kt` (`SignupPasswordStep.kt`); `MfaStep.kt` holds public models;
  - tests are `XTest`.
  - Use the words the code already uses (`Reducer`, `Engine`, `Host`, `Renderer`, `Store`); don't coin new ones.
- **STY-8. Words for MFA** (in new code and KDoc, strings, public KDoc, EXAMPLES.md and PR text):
  - The login hands MFA an **additional step** (the server's continuation, `EmbeddedLoginError.MfaRequired`).
  - The user picks from **eligible factors** (`NoEligibleFactors` when there are none).
  - A **factor** is one way to prove who you are: push, phone, email, authenticator app, recovery code.
  - Don't call MFA the "second" step or factor. Older internal KDoc does; leave it unless you are rewriting that line anyway (`STY-2`). The public and EXAMPLES uses are listed in [§17.3](#173-docs-and-kdoc-that-are-not-true).

### 10.3 Docs

- **DOC-1. A feature PR updates `EXAMPLES.md`** when it changes public API or behaviour an app relies on. That includes "Flow Behaviour", the passkey setup notes and version requirements.
  - Raising `auth0` in `libs.versions.toml` updates every "requires Auth0.Android" line in EXAMPLES.md and README in the same PR.
- **DOC-2. `CHANGELOG.md`, `.version` and the README's version line change only in the release PR** ([§14.2](#142-release)).
- **DOC-3. README and EXAMPLES snippets must compile against the current API.** Known stale snippets are in [§17.3](#173-docs-and-kdoc-that-are-not-true).

---

## 11. Rules: testing (TST)

- **TST-1. The test stack:** plain JVM unit tests in `universal_components/src/test/`, with JUnit 4, MockK, Truth (`assertThat`) and kotlinx-coroutines-test.
  - There is no Robolectric, no Compose UI test and no `androidTest` source set. Don't add them (`STY-3`).
  - The version catalog and `app/build.gradle` still list `androidTestImplementation` libraries, and both modules set an instrumentation runner. They are leftovers: no module has an `androidTest` source set.
  - `unitTests.returnDefaultValues = true` makes Android stubs return defaults. Mock a static with `mockkStatic` when its behaviour matters (`Log`, `SystemClock`, `TextUtils`, `Base64`).
  - Words are tested with a MockK `Resources` and real `R.string` ids (`MfaMessagesTest`), never by reading `strings.xml`.
- **TST-2. What gets a test:**
  - every new state, intent, branch, error mapping and retry path;
  - ordering and race cases: a second tap, a late answer, leaving mid-request, cancellation, Back while busy;
  - fixing a bug starts with a test that fails without the fix.
  - There is no coverage gate (JaCoCo isn't run); this list is the bar.
- **TST-3. Reducers and step files are tested as plain functions:** `SignupReducerTest`, `SignupPasswordTest`, `SignupPasskeyTest`, `MfaReducerTest`, `MfaStepMapperTest`.
  - There is no dispatcher and no mocked collaborator. The SDK's `Credentials` is the one `mockk`, because it can't be built by hand.
- **TST-4. ViewModel and engine tests:**
  - ViewModel tests: `Dispatchers.setMain(StandardTestDispatcher())` in `@Before`, and `resetMain()` plus `clearAllMocks()` in `@After`. Each sets this up itself; there is no shared `MainDispatcherRule`.
  - Engine tests (`MfaEngineTest`, `MfaEngineLockTest`) don't touch Main: they pass a scope.
  - `runTest`, with `advanceUntilIdle` / `advanceTimeBy` / `runCurrent`.
  - The repository interface is a MockK mock, and the reducer or engine is real.
  - `CompletableDeferred` or `InFlightRequest` holds an answer "in flight".
  - Collect effects and events in `backgroundScope` with `UnconfinedTestDispatcher(testScheduler)` when the first one must be seen at once. `LoginFlowViewModelTest` also collects buffered events with a plain `launch { flow.toList(list) }` and `job.cancel()`.
  - Undo `mockkObject` and `mockkStatic` in `@After` (`unmockkAll()` or `unmockkStatic`). `clearAllMocks()` doesn't, and all tests share one JVM.
  - Never call `Auth0UniversalComponents.initialize` in a test: it can run once per process. Stub the object with `mockkObject` and `every`. Reset a process-wide singleton in `@After` through its `@VisibleForTesting` hook (`TokenManager.setInstance(null)`).
- **TST-5. Repository tests use a real `EmbeddedAuthSteps` around a MockK `EmbeddedAuthClient`.**
  - SDK objects are built with the helpers in `test/.../data/embeddedauth/EmbeddedAuthFakes.kt`: `step(...)`, `failingWith`, `sdkException`, `InFlightRequest` (`answer`, `fail`, `finished`), `sdkInstance` (SDK constructors are internal to Kotlin but public on the JVM), `signupOffer`, `confirmSignup*`, `signupPassword`, `passkeyOffer`, `passwordPolicy`, `ES256`/`RS256`.
  - `sdkInstance` finds SDK constructors by reflection, so an Auth0.Android bump can break it at run time, not compile time. A bump runs the whole suite, and fixes `sdkInstance` calls in the same PR.
  - `step` and `failingWith` are built on My Account's `data/FakeRequestImpl.kt`. My Account tests use it with `TestData.kt`.
  - Extend these helpers rather than writing new ones.
- **TST-6. Test retries against a session that is really gone.**
  - The SDK ends the session on every failure except a continuation (`InsufficientAuthorization`), a network error or a 5xx. On those it keeps its copy, though the server may have dropped its own.
  - The last step is the exception. Once the server issues the code, the SDK has already cleared the session, so a network error or 5xx on the token exchange that follows ends the flow. A mocked `EmbeddedAuthClient` can't show this; test the mapping and say so.
  - A retry test shows the retry still works then: that it opens a new session or ends the flow as designed.
  - See `EmbeddedSignupRepositoryImplTest` (region "a session that ended") and `EmbeddedLoginRepositoryImplTest` (regions "sessions" and "retrying a step").
  - There is no shared session-aware fake client; each repository test builds the lost session by hand.
- **TST-7. Never wait for real time.**
  - Countdowns use a virtual clock: `kotlin.time.TestTimeSource`, or the private `VirtualTimeSource` in `SignupViewModelTest` and `LoginFlowViewModelTest` (copied, not shared; its `sleep()` stands for a device that slept). Move it to a shared test file before a third test needs it.
  - Coroutine delays use the test scheduler.
  - No `Thread.sleep`, and no real `delay` without virtual time.
- **TST-8. Every new secret or personal field gets a `toString` test** (`SEC-2`).
  - Name it with "never prints", "never printed", "never written out" or "never writes … out", as the existing ones are. Find them all with `grep -rnE 'never (print|writ)' universal_components/src/test`.
  - Examples: `LoginFlowViewModelTest` "submit password - the intent - never prints the password", `SignupPasswordTest`, `MfaStepTest`, `CredentialManagerUtilTest`.
- **TST-9. Public growth gets a compatibility test** (`API-3`): older constructor forms still compile and keep their defaults.
- **TST-10. Test names and layout:**
  - Names are backticked: `subject - condition - outcome`, or `subject - outcome` when there is no condition. Use plain words, e.g. `` `code sent - a resend - stays on the code screen with the error gone and the wait started again` ``.
  - Group with `// region` comments in any new test file with more than one theme (several older ones have none).
  - Separate arrange, act and assert with blank lines.
  - Keep fixtures in a companion object or a private helper at the bottom.
  - Test files mirror the main package.
- **TST-11. NEVER delete or weaken a test to make a change pass.** If behaviour changes on purpose, change the test and say so in the PR.

---

## 12. Feature guides

### 12.1 Embedded login (first factor)

**Entry.** `EmbeddedLoginScreen`:

```kotlin
@Composable
fun EmbeddedLoginScreen(
    connection: String,
    onAuthenticated: (Credentials) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    themeConfiguration: Auth0ThemeConfiguration = Auth0ThemeConfiguration.Default,
    onMfaError: (MfaError) -> MfaErrorHandling = { MfaErrorHandling.NotHandled },
    mfa: MfaConfiguration = MfaConfiguration(),
    preference: EmbeddedLoginPreference = EmbeddedLoginPreference.Server,   // Server | Code | Password
    entry: EmbeddedEntryConfiguration = EmbeddedEntryConfiguration.Default, // logo, layout, words, link colour
    signup: EmbeddedLoginSignup = EmbeddedLoginSignup.Offered,              // Offered | Hidden
    passkey: EmbeddedLoginPasskey = EmbeddedLoginPasskey.Hidden,            // Offered | Hidden
    onAccountCreated: () -> Unit = {},
)
```

**What it does:**

- It applies `Auth0Theme` and provides `LocalEmbeddedEntry`.
- It builds the ViewModel with the key in `STA-5`. Changing `connection`, `preference`, `signup` or `passkey` starts the sign-in again.
- With `signup = Offered`, `LoginWithSignup` slides sign-up over the login:
  - the route is `rememberSaveable`;
  - the login's typing is kept by `rememberSaveableStateHolder`;
  - sign-up's ViewModel is built the first time it opens;
  - leaving sign-up removes its saved state.

**Types:**

| Type | Its one job |
|---|---|
| `LoginFlowViewModel` | The state machine. Owns `CodeCooldown` and each visit's `MfaEngine` |
| `LoginState` | The step on show: `Loading`, `CollectOtpIdentifier` (email, phone or username), `CollectOtpCode`, `CollectCodeDelivery`, `CollectPassword`, `Mfa`, `AwaitingApp`, `Authenticated`, `Failed(error, retryTo)`, `NoMethodsAvailable` |
| `LoginIntent` | What the user did: `Start`, `SubmitIdentifier`, `SwitchMethod`, `SubmitOtp`, `SubmitPassword`, `UsePassword`, `UsePasskey`, `OpenSignUp`, `PasskeyAnswered`, `SendCode`, `ChooseDelivery`, `Resend`, `Retry`, `LeaveMfa`, `MfaErrorAnswered` |
| `LoginEvent` | Once only: `Authenticated(credentials)`, `MfaFailed(error)`, `ShowPasskeySheet(requestJson)` |
| `LoginRenderingHost` | Collects state; the one `BackHandler`; events; the passkey sheet; `MfaForegroundEffect`; headless MFA publishing; `SecureWindow` for a new recovery code |
| `plan()` / `ScreenPlan` / `LoginRenderer` | Step to screen plan, then plan to composable; `EmbeddedLoginError.text()` picks the words |
| `EmbeddedLoginRepository(Impl)` | The only way the login talks to Auth0. Tracks the session's state, the last next actions, and the passkey offer |
| `EmbeddedLoginErrorMapper`, `NextActionMapper` | SDK error to `LoginFailure(error, canRetryStep, cause)`; `NextAction` to `LoginOption` |
| `CodeCooldown` | The resend wait for the last (method, identifier) |

**Journey:**

- **Discover.** Every sign-in session opens with `authorize`, with one fixed set of capabilities for the whole sign-in, chosen by the app's `signup` and `passkey` settings:
  - always `CAPABILITIES` (in `EmbeddedLoginRepositoryImpl`): identify email/phone/username, challenge email/phone/push, verify OTP/password/OOB, verify and confirm a recovery code;
  - `SIGNUP_CAPABILITIES` (`SIGNUP`, `CONFIRM_SIGNUP`) only with `signup = Offered`;
  - `VERIFY_PASSKEY` only with `passkey = Offered`.
  - A test pins the set (`discover - tells the server only what these screens can drive`).
- **New sessions.** Each of these opens a new session, with a new `authorize` and the same set:
  - a resend;
  - an identifier sent again (after Edit, changed or not);
  - "Continue with a password";
  - a code asked for after a wrong password;
  - a sign-in the server ended;
  - a passkey tapped after an identifier was typed, or after its last challenge was answered;
  - Try again after the first load.
  - These stay on the session: the first code right after identify (including the delivery choice's Continue and "Email me a code" right then), and every code or password check.
- **First screen.** The first of email, phone or username in the **server's order**. The others become "Continue with …" buttons on the first screen only.
  - The passkey button and the sign-up link appear only when the server offers them and the app turned them on. The passkey button is the first "Continue with" button.
  - If no email, phone or username method is offered, the screen is `NoMethodsAvailable`. A passkey alone isn't enough.
- **Identify.** Then follow what the server lists first:
  - a password lists first: the password screen, with a code button when a code is offered too. It reads "Email me a code", "Text me a code" or "Call me with a code"; a phone's goes the first way the server lists, with no choice;
  - a phone with more than one way to get its code: the delivery choice;
  - otherwise the code is sent at once.
  - When a code leads and a password is also offered, the code screen and the delivery choice offer "Continue with a password". It asks the server again on a new session. If no password is offered any more, the identifier screen shows "password not available".
- **`preference`** only decides whether a code or a password leads after identify, for an email or a phone number when the server offers both. It never adds a method, and never changes the order of the first-screen methods. A username always goes to its password.
- **Verify.** Ends in `Authenticated`, or in `MfaRequired(factors)`, which starts MFA, or in an error (placement below).
- **Phone + password** is enabled: `PASSWORD_METHODS` in the repository includes phone.

**Back:**

| Where | Back does |
|---|---|
| MFA, running | MFA's own Back ([§12.3](#123-mfa-challenge)) |
| MFA, ended on its error screen | Leaves MFA for the first screen |
| Waiting for the app (`AwaitingApp`) | The first screen |
| A request in flight on a screen (`isBusy`: Continue, Verify, Resend, a code or password button, the passkey button) | Nothing: it waits for the answer. The top-bar arrow is disabled |
| A code reached through the delivery choice | The delivery choice |
| A code sent without a choice, the delivery choice, the password screen | The identifier screen, with what was typed kept |
| Another method's identifier screen | The first screen |
| The first screen, loading, an error, no methods | Leaves (`onExit`). The first load is not "in flight" in the sense above: Back leaves |

The rows are checked in this order, and the first that matches wins (`LoginFlowViewModel.goBack`).

- Leaving, or signing in, ends the run (`isRunning = false`), so the next `Start` discovers again on a new session. A `Start` while the flow runs keeps the user's place.

- "Edit" on a code, password or delivery screen is Back, so it is ignored while a request is in flight too.
- "Start over" on MFA's error screen is its own intent (`LeaveMfa`), not Back, so a second tap during the slide can't leave the login.

**Where errors show:**

| Error | Shown |
|---|---|
| Wrong code, expired code, code no longer valid | Inline on the code screen. After an expired or no-longer-valid code, Resend opens at once and Verify is off. After a wrong code, the wait goes on |
| Wrong password | Inline on the password screen. A username the server has no password step for reads the same, but shows on the username screen, because it was found while identifying |
| Code not sent, password not available | Inline on the identifier screen |
| Too many wrong codes, too many attempts, too many logins | Inline, on the screen the user was on. A limit hit during the first load is the full-screen error |
| Passkey: none found, failed, connection lost | Inline, under the passkey button |
| Passkey not offered or unavailable on the device | The button goes away, and the message shows under the field |
| Everything else, for example invalid identifier, leaked password, no next steps, session expired, IP blocked, consent required, connection missing, network, server, unknown | Full screen (`FlowErrorScreen`) |

**Try again leads to:**

| Failed during | Try again |
|---|---|
| The first load | Loads again, on a new session |
| Identify, sending a code, switching to the password | The identifier screen, with the typed value and phone country kept |
| A code check | The code screen |
| A password check | The password screen |
| A passkey (full-screen failures only) | Loads again, on a new session, as after the first load |

**Codes:**

- Resend opens 60 seconds after each code is sent (`CodeCooldown.DEFAULT_WAIT`).
- The wait counts on while the user is on another screen, and the password screen shows the same wait.
- It tracks only the last (method, identifier).
- Continue on the delivery choice sends at once, even right after a code went out (Back from that code). Each code sent starts the 60 s wait again. Resend and "Email me a code" stay locked until it ends.
- Codes are 6 digits (`CODE_LENGTH`).

**Passkey:**

- One answer per challenge. A tap while the challenge is on its way asks the server once.
- A closed sheet changes nothing: the first screen comes back as it was, errors included.
- A server that stops offering passkeys removes the button until the next discovery. A device that can't show the sheet removes it for the life of the ViewModel.
- A lost connection during verify is never resent: the next tap gets a new challenge.
- A rate limit while a passkey is checked shows under the field, not under the button.
- A passkey the server rejects (`INVALID_PASSKEY`) logs the app-registration hint once, at `w`, in the repository: the app may not be registered, so check its package name and SHA-256 certificate fingerprint. `LoginFlowViewModel` logs a `w` only for a failed passkey and for a passkey button that goes away; no passkey on the device, a lost connection and a rate limit log nothing at `w`. A network failure or an answer the SDK refused logs no hint. The hint is not shared: each repository has its own `PASSKEY_REJECTED_HINT`, and sign-up's also names the custom domain.

**Not supported:** password reset (a leaked password only tells the user to reset), password-manager autofill (it needs a newer Compose than the pinned BOM; a BOM bump is a maintainer's call), and codes for anything but email and phone.

**Adding a first-factor method touches:**

1. `LoginOption`, and `NextActionMapper`;
2. the `EmbeddedLoginRepository` interface, and in `EmbeddedLoginRepositoryImpl`: `CAPABILITIES`, `identifierType`, `offerTo`, `PASSWORD_METHODS` and the repository functions;
3. `FIRST_FACTORS` (in `LoginFlowViewModel`'s companion);
4. `LoginState` and `LoginIntent`, plus the guards in `send`;
5. `plan()`, a screen in `screens/`, and everything that **falls back to email silently**, which the compiler won't list:
   - the `else ->` of `when (plan.method)` in `LoginRenderer`, and its helpers `fieldLabel`, `editDescription`, `sendCodeTitle`;
   - `continueWithTitle`, `continueWithIcon` (`LoginAlternativeButton`);
   - the `text()` words that read the method (`InvalidCode`, `CodeNotSent`, `InvalidIdentifier`, `InvalidPassword`);
   - the hand-written `== LoginOption.PhoneOtp` / `Username` checks in `LoginFlowViewModel` (`follow`, `usePassword`, `identifierStep`) and in the repository (`identify`, `phoneCodeChoice`, `startOtp`, `passwordGone`);
6. `EmbeddedLoginError` cases, `EmbeddedLoginErrorMapper` for a new SDK error, their `text()` words, and `strings.xml`;
7. the ViewModel and repository tests;
8. EXAMPLES.md;
9. a parity check against iOS.

### 12.2 Embedded sign-up

**Entry.**

```kotlin
@Composable
fun EmbeddedSignupScreen(
    connection: String,
    onAuthenticated: (Credentials) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    themeConfiguration: Auth0ThemeConfiguration = Auth0ThemeConfiguration.Default,
    entry: EmbeddedEntryConfiguration = EmbeddedEntryConfiguration.Default,
    passkey: EmbeddedLoginPasskey = EmbeddedLoginPasskey.Hidden,
    onAccountCreated: () -> Unit = {},
)
```

- The same flow opens from the login's "Sign up" link (`LoginWithSignup`).
- With one kind of identifier, its own entry screen is drawn. With more than one, one form. An entry screen also comes back, in either case, when the server asks for a kind after a code.
- The "Log in" link shows only when sign-up was opened from the login, and only on an entry screen, never on the form of several identifiers. In the login, that link, and Back from a screen where Back leaves, both return to the login.

**Session.** A sign-up has its own `EmbeddedAuthClient`, built lazily the first time its ViewModel is created (`LAY-5`).

- The SDK flow is `authorize` → `signup` → `identify` → `challengeEmail` / `challengePhone` → `verifyOtp` → `confirmSignup`.
- `authorize` advertises only the steps sign-up has screens for.

**The loop** (`SignupContract.kt`):

| Type | Its one job |
|---|---|
| `SignupIntent` | What the user did: `Start`, `SubmitForm`, `SubmitCode`, `ChooseDelivery`, `Resend`, `SubmitPassword`, `ContinueWithoutPassword`, `CreatePasskey`, `ContinueWithoutPasskey`, `PasskeyAnswered`, `Retry`, `Back`, `Leave` |
| `SignupOutcome` | The server's answer in sign-up terms. Only `SignupViewModel` creates these |
| `SignupCommand` | Work for the ViewModel. The reducer never waits or calls the server: `Open`, `Identify`, `SendCode`, `ReplaceExpiredCode`, `Verify`, `CreateAccount`, `CreateAccountWithPasskey`, `CountDownResend`, `CancelWork` |
| `SignupEffect` | What the host does, once: `SignedIn`, `AccountCreated`, `Verified(kind)` (a toast), `ShowPasskeySheet`, `Exit`. Sign-up never navigates |
| `SignupState` | One case per screen: `Idle`, `Loading`, `Creating`, `Form`, `Delivery`, `Code`, `Password`, `Passkey`, `Authenticated`, `Unavailable`, `Failed(error, retry)` |
| `SignupDraft` | What one sign-up collected: roles, what's next, typed and verified identifiers, `needsPassword`, `refusedPasskeys` |
| `SignupReducer` + `SignupPasswordStep.kt`, `SignupPasskeyStep.kt`, `SignupForm.kt` | **Pure** rules. No Android, no coroutines, no SDK calls (SDK value types such as `PhoneDeliveryMethod` and `Credentials` appear in its types). A late answer for a screen the user left is dropped |
| `SignupViewModel` | The store: sets the state, clears `typedPassword` unless `keepsPassword`, runs the commands in order, sends the effect |
| `SignupHost` | Draws, handles effects (toasts, the passkey sheet, the app's callbacks), the one `BackHandler`, `LeaveWhenDisposed` |
| `SignupMenu.kt`, `SignupErrorMapper.kt` | The only readers of the server's sign-up menu and error descriptions |

**Journeys:**

- **The server decides.** Its menu decides each next screen, never a fixed order: what is asked for, what is required, and in what order.
- **One form, one identifier at a time.** Email and phone are typed on one form but sent one at a time, required kinds first and email before phone. The rest wait in the draft, and the next is sent once the one before is verified.
  - An optional field left empty is left out. Once typed, it must be verified.
  - A verified row is read-only.
- **Codes.** Resend opens 60 seconds after each code is sent (`RESEND_WAIT_SECONDS`, the same as `CodeCooldown.DEFAULT_WAIT`), and sends the way the last code went. The wait keeps counting on an error screen shown over the code screen.
- **Phone.** A phone with more than one delivery gets the choice screen. With one way, the code goes at once that way (a text, or a call when that is the only one).
  - An expired phone code can be replaced only while nothing else is verified: Resend opens at once and sends `ReplaceExpiredCode`.
  - An expired email code ends the sign-up.
- **Password.** Once every identifier is verified, the password screen shows the server's rules, ticked as the user types. Create account is enabled when the password isn't empty and every rule is met.
  - "Continue without password" shows only when the password is optional.
  - Server `PasswordRequired` makes it required from then on.
  - A connection that takes no password after all (`PasswordNotAccepted`) gets the account request once more without it. If no password was sent, the sign-up ends.
  - The rules are the server's ASCII sets (a–z, A–Z, 0–9, and the 33 specials including space). Length is counted in UTF-16 units.
  - The rules are a guide; the server checks its whole policy.
- **Passkey** (only with `passkey = Offered`, and only an ES256 offer). "Create a passkey" follows the last code, or "Continue without password".
  - Create account on the password screen always creates the account with the password only. A passkey follows only "Continue without password", which shows only while the password is optional.
  - Each offer is answered once. A refusal brings a new offer or none.
  - The third refused passkey (`MAX_REFUSED_PASSKEYS` = 3) drops the offer, or ends the sign-up with "Start over" when the passkey is required.
  - A closed sheet is not counted as a refusal.
  - A device that can't create a passkey drops the offer, or ends the sign-up with "Start over" when the passkey is required.
  - A lost connection while sending the passkey **ends** the sign-up, because the account may exist.
  - "Continue without a passkey" creates the account with neither credential.
  - The library can't remove a passkey the server refused.
- **Existing account.** If the server signs the user in at verify, that is a normal `onAuthenticated`. `onAccountCreated` is not called.
- **"Sign-up isn't available"** (`Unavailable`). Shown when:
  - the server offers no sign-up;
  - a required kind has no screen (for example a username);
  - nothing is required;
  - a passkey is required and the app turned passkeys off, or the account step offers no passkey this flow can create (no ES256 key).
- **"Start over" endings, not `Unavailable`:**
  - a menu that asks for nothing this flow can give, after opening or after a code (`SignupNext.NothingToDo`);
  - a required passkey refused for the last time, or one the device can't create;
  - **more steps required** (for example MFA after sign-up), which is not run yet.
- **Leaving.** When the host leaves the composition (not for a rotation), `Leave` ends the sign-up, verified identifiers included, and the next visit starts a new one.
  - A request already started (account creation) finishes, and its answer tells nobody.
  - The one exception: if the screen goes away while the next identifier is being sent after an accepted code, the error screen comes back, and Try again sends it.

**Back:**

- Back waits while a request is running (`isBusy`), and always while `Creating`. Leaving then would create the account and drop its credentials.
- A code or delivery screen goes back to the form (several identifiers) or to its entry screen.
- The password and passkey screens go back to the entry or form, keeping what was left.
- Back from the passkey screen after "Continue without password" returns to the password screen.
- Anywhere else, Back leaves (`Exit`).
- Edit and Back **send nothing**.
- Continue with an unchanged value also sends nothing from the form of several identifiers, and from the password and passkey screens.
- With a single identifier, Continue on its entry after Back from its code or delivery screen sends it again, and a new code goes out.
- A changed value for an identifier already verified, sent after Back from the password or passkey screen, starts a new sign-up for it (`Identify(startsOver = true)`) and forgets `needsPassword`: the verified code is spent.

**Errors:**

- `SignupError` is Fixable (inline under its field, choice or button), Transient (full screen, "Try again") or Fatal (full screen, "Start over").
- A 5xx is Fatal (`Ended`), because the server may have dropped the sign-up as it failed. This differs from the login, which treats a 5xx as retryable, on purpose (EXAMPLES.md documents it).

**Try again** (`SignupRetry`):

| Retry | What happens |
|---|---|
| `ReturnTo(state)` | The screen as it was, with its countdown resumed |
| `CreateAccount` | Create the account again. If the SDK has no session left (the connection dropped on the token exchange), the retry ends on "Start over" |
| `ContinueAfterVerified` | Send the held next identifier again |
| `ResendPassword` | The same password request again, full screen (same caveat as `CreateAccount`) |
| `Reopen` | Open the sign-up again; the button reads "Try again" (the opening lost its connection) |
| none | The sign-up is over; the button reads "Start over", and it opens a new one |

**`onAccountCreated`** is called once, on the main thread, right after `onAuthenticated` returned, for every way an account is created (`API-5`). "Account created" is the app's to show, on its next screen.

**Toasts.** The library shows an "Email verified" or "Phone number verified" toast over the screen that follows an accepted code: the next identifier's screens, an entry the server asks for, or the password or passkey screen. It shows none when the account is created right after the code.

**Adding a sign-up identifier kind touches:**

1. `SignupKind`, and `recoversExpiredCode` (`SignupModel.kt`);
2. `SignupMenu.kt`: `identifierType`, `capabilities`, `toSignupKind`, `asksFor` and the challenge mapping;
3. nothing in the repository's `CAPABILITIES`, which builds itself from `SignupKind.capabilities`; extend the test `open - tells the server only what these screens can drive`;
4. `SignupErrorMapper.kt` (`rejectedKind`) and `SignupErrorText.kt`;
5. `SignupHost.kt`: the entry screen for the kind, `codeTitle`, `codeLabel`, `verifiedToast`;
6. `SignupForm.kt` and `SignupFormScreen.kt` (one field and one flag per kind);
7. `strings.xml`;
8. the reducer, menu and repository tests;
9. EXAMPLES.md;
10. **by hand**, because the compiler lists only the exhaustive `when`s: the plain comparisons such as `recoversExpiredCode`, a delivery of `null` for an email (`SignupContract.kt` KDoc), `IdentifierType.toSignupKind` (forget it, and the new kind reads "Sign-up isn't available"), and the `?: SignupKind.Email` fallbacks in `SignupHost`.

### 12.3 MFA challenge

**Ownership.** MFA runs inside embedded login, on the first factor's session.

- `LoginFlowViewModel` starts it on `EmbeddedLoginError.MfaRequired(factors)`, which a code, password or passkey check can return.
  - Each visit gets a new `MfaEngine(MfaReducer(factors), mfaRepository, hostScope = viewModelScope, onEffect = …)`.
  - It shows `LoginState.Mfa` **before** `engine.start()`, so an ending reached while starting replaces it.
- The factors come from `toMfaFactors()` (`MfaFactorMapper`), which the login repository calls when the first factor ends in `MfaRequired`.
- `MfaHost` draws it. A headless app draws it from an `MfaStepStream` (see Customising).
- Enrollment during login and step-up are not supported. Process death starts the sign-in again.

**The loop** (`MfaContract.kt`):

| Type | Its one job |
|---|---|
| `MfaRound` | One round's factors and its list rules: `canSwitch` (more than one factor) and `showsList` |
| `MfaState` | What to draw: `ChooseFactor`, `SendingChallenge`, `PushWaiting`, `CodeEntry`, `SaveRecoveryCode`, `Failed` |
| `PushPhase` / `CodePhase` | What is on its way on a push or code screen: `Waiting`, `Checking`, `Resending` / `Ready`, `Verifying`, `Resending`. Back, "Verify another way" and late answers are decided by phase |
| `MfaIntent` | What the user did: `SelectFactor`, `ChooseAnotherFactor`, `Back`, `Cancel`, `SubmitCode`, `ConfirmRecoveryCode`, `Resend` |
| `MfaOutcome` | What the server answered: `PushSent`, `PushPending`, `SignedIn`, `PushRejected`, `AnotherFactor`, `CodeSent`, `CodeRejected`, `CodeFailed`, `RecoveryCodeRotated`, `SendFailed`, `CheckFailed`. Only `MfaEngine` creates these |
| `MfaCommand` | Work for the engine: `SendPush`, `SendPhoneCode`, `SendEmailCode`, `VerifyCode`, `ConfirmRecoveryCode`, `SchedulePushCheck`, `CheckPush`, `CancelChallengeWork`, `CountDownResend` |
| `MfaEffect` | How MFA ended, once: `Authenticated`, `Restart`, `Failed`. MFA never navigates |
| `MfaUpdate` | The reducer's answer: the new state, the commands to run in order, and at most one effect |
| `MfaReducer` | Every rule about what a state does with an intent, an outcome, a wait being over, or the app coming back, in one place, **pure** |
| `MfaEngine` | Runs commands; applies updates only while its job is active; stops after its first effect. It decides only when a call may go out (`request`), the clocks and whether the app is in the background |
| `MfaStepMapper` | `MfaState` to the public `MfaStep` models: the only place a model is built from a state. (`MfaHost` builds its own empty `LoadingModel` for the wait for the app.) |

**Factors and order.**

- `MfaFactorMapper` keeps push, phone (one factor per way; text when the server names none), email (even when the first factor used it), authenticator app (TOTP) and recovery code.
  - Anything else is dropped, and a factor the server repeats is listed once.
- The order is push, authenticator app, phone text, phone voice, email, recovery code (`listRank`), keeping the server's order within each kind.
- A round with no usable factor ends MFA at once with `NoEligibleFactors`, without calling the server. That includes a first menu with nothing usable in it, and the server itself saying there is no eligible factor.
- Round 1 with one factor selects it straight away. Otherwise the list shows. From round 2 the list always shows, even with one factor.
- There is no limit on rounds.

**Push:**

- The wait between checks is the server's, kept between 1 and 60 s (`CON-7`).
- Network failures on a check are retried quietly, at the same pace and without a second push, up to 3 in a row (`QUIET_RETRIES`). The next one ends MFA.
  - Failures while the app is in the background don't count.
  - Any other check failure ends MFA at once.
- Coming back to the foreground, after the app really left, checks at once a push that is between checks (a check already on its way is left to answer). A rotation's stop doesn't count (`MfaForegroundEffect`).
- Resend sends the push again to the same device.
  - It needs the server's offer and the 60 s wait.
  - It replaces the checks until it is out.
  - A failed push resend ends MFA.

**Codes:**

- Resend opens when 60 s have passed since the last send (`RESEND_COOLDOWN_SECONDS`, a client-side wait) and the server still offers it.
- Only a whole code is sent:
  - six ASCII digits;
  - or a recovery code that isn't empty once invisible characters (`\p{Cf}`) and outer spaces are removed (`cleanedRecoveryCode`). The cleaned text is what is sent.
- An expired code, with another on offer, locks Verify and opens Resend at once. With none on offer, MFA ends.

**Recovery code.** A right code never signs in by itself.

- The server answers with a new code, which shows on `SaveRecoveryCode` with the window secured.
- The user confirms they saved it. Then the sign-in finishes, or the next round starts when the server asks for one more factor.
- The new code is the only copy. Back or Cancel on that screen loses it.
- If the user Cancels while the typed code is being checked, that code is used up and its replacement is dropped.
- `SEC-7` applies.

**Back and Cancel:**

- From a push or code screen, Back goes to the list when it shows.
  - Otherwise MFA ends (`MfaEffect.Restart`), and the sign-in starts over on the first screen, keeping what was typed for the same method.
- From the list, while a challenge is being sent, or from the new recovery code screen: the same ending.
- Back is ignored while a resend is going out, a code is being checked, or the new recovery code is being confirmed.
- Once MFA has failed, the reducer ignores Back, and the login leaves MFA (`leaveMfa`).
- `Cancel` leaves MFA at once from any screen except the error screen, even while a request is on its way.
  - It is a replaced or headless screen's `cancel`; the standard screens never send it.
- "Verify another way" needs more than one factor in the round.
  - On a push, it works except while the push is being sent again.
  - On a code screen, it works only while nothing is being checked or sent.
  - From round 2 the list can show with one factor, but "Verify another way" then does nothing.

**Retry semantics (`ERR-5`):**

- "No answer" means `MfaError.Network`: no connection, or a timeout that may have reached the server.
- A code check with no answer keeps the screen, so the same code can be sent again. The standard screen keeps what was typed; a replaced screen keeps its own.
- A code resend that fails with network or too-many-attempts keeps the code screen. Resend opens again after 60 s, or at once if the code on show had expired.
- A first send that fails ends MFA, and so does any failed push resend.
- A recovery-code confirm with no answer keeps the code; Continue confirms again without checking it again.
- Every other failure of a send, a check or a confirm ends MFA.

**Late answers.** Only a push check's answer is heard after the user left its screen, because the check runs outside the `request` lane. Of its answers, these still count while MFA runs:

- sign-in;
- "another factor" (a new round, which cancels earlier challenge work first);
- a rejected push;
- a non-network check failure.

A send, code check or confirm the user left is cancelled, and its answer is dropped (`CON-2`). Everything else counts only on the screen and phase it belongs to.

**Endings** (`LoginFlowViewModel.finishMfa`, the one place an ending is recorded):

- Sign-in records `SignedIn`, then goes through the login's normal sign-in (`onAuthenticated`).
- `Restart` (Back or Cancel) records `Cancelled`, sends no event, and shows the first screen.
- Leaving an error screen keeps that error as the result.
- Every error ending sends one `MfaFailed`, and the host passes it to the app's `onMfaError`.
- Only `NoEligibleFactors` also moves to `AwaitingApp` (a spinner) until the app answers:
  - `NotHandled` (the default) shows MFA's "not available" screen;
  - `Handled` leaves the spinner for the app to take over;
  - an answer that comes after the user went back is dropped.
- For any other error the error screen stays, whatever the app answers.
- `mfaResult` keeps the last ending, and is cleared when the next MFA starts.

**Customising** (`MfaConfiguration(messages, screens, presentation)`):

- `MfaMessages { … }` replaces words.
  - Defaults are `auth0_mfa_*` strings.
  - Set only what you change.
  - `ResolvedMfaMessages.from(context)` is for previews and headless apps.
- `MfaScreens { pushChallenge { … }; phoneChallenge { … }; emailChallenge { … }; totpChallenge { … }; recoveryCodeChallenge { … }; authenticatorList { … }; error { … } }` replaces a screen.
  - A replacement gets the same model and the resolved words.
  - The loading screen can't be replaced.
- `MfaPresentation.Headless(MfaStepStream)` lets the app draw every MFA screen from `stream.step` / `stream.result`.
  - The app creates the stream once (`remember`).
  - The login keeps its frame (navigation bar) and its Back.
  - The library still draws the wait for the app and the `NoEligibleFactors` screen. `stream.step` is null then.
  - `ErrorModel.leave()` returns to the first screen.
- Public models (the types in `MfaStep.kt`, `MfaConfiguration.kt` and `MfaError.kt`, plus `MfaMessages`, `MfaScreens` and `ResolvedMfaMessages`) grow under `API-3`: new fields last with a default, shorter constructors kept. `API-3` lists the ones that don't meet it yet.
- Row ids are `push:<index>`, `phone:<index>:<TEXT|VOICE>`, `email:<index>`, `totp` and `recovery_code` (pinned by `MfaStepMapperTest`).
  - Apps pass them back to `select(rowId)` unchanged and may match on them, so don't change the format without `API-2`.

**Adding an MFA factor touches** (the reducer knows the factor kinds, so it changes; the engine changes only when the factor needs a new command, `PAR-2`):

1. `MfaFactor`: a direct subtype for a challenge like push, `Code` for a typed code, `Sent` when the server sends the code;
2. `MfaFactorMapper` (the mapping and its `listRank`);
3. `CAPABILITIES` in `EmbeddedLoginRepositoryImpl`, if the factor needs a new SDK capability: the server offers only what the app says it can drive;
4. `MfaRepository` and `MfaRepositoryImpl`;
5. an `MfaCommand.SendX`, if a code is sent;
6. `MfaReducer` (today its private helpers `select`, `sendCode` and `sendable`);
7. `MfaEngine.runCommand`, only if step 5 added a command: the call only. It goes through `request`, so a new factor adds no waiting rule. A typed code with nothing to send (like the authenticator app) needs no engine change;
8. an `MfaFactorId` constant and a model in `MfaStep.kt` (no new `MfaStep` case);
9. `MfaStepMapper` (today `toModel`, `row`, `factorId`, `rowId` and the icon);
10. an `MfaScreens` shortcut;
11. `MfaMessages`, `ResolvedMfaMessages`, `MfaMessagesResolver` and `strings.xml`;
12. a standard screen (a code factor reuses `MfaCodeEntry`), a branch in `MfaHost`, and `Row.words`;
13. tests: `MfaReducerTest`, `MfaEngineTest` (and `MfaEngineLockTest` for the request lane), `MfaStepMapperTest`, `MfaStepStreamMirrorTest`, `MfaRepositoryImplTest`, the factor order in `EmbeddedLoginRepositoryImplTest`, `MfaMessagesTest`, `MfaScreensTest`, and `MfaStepTest` for public compatibility;
14. EXAMPLES.md.

### 12.4 My Account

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
- `initialize` and `TokenProvider` have no KDoc yet, so this section is their only written contract. Put these facts in their KDoc the next time they are touched (`API-9`).
- Apps also set the manifest placeholders `auth0Domain` and `auth0Scheme` (README "Setup for Authentication"). The library's own `build.gradle` sets placeholder values for its own build; don't remove them.

**`TokenProvider`** (`token/TokenProvider.kt`):

```kotlin
interface TokenProvider {
    suspend fun fetchCredentials(): Credentials                                         // the email prefill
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
- **Step-up.** An `Auth0Error.MfaRequired` from a My Account call makes `ErrorHandler` run `mfaRecoveryHandler`. That is Universal Login (`WebAuthProvider`) with the scheme, the scope and the My Account audience.
  - The new API credentials go into `TokenManager`, and the failed call is retried.
  - Nothing is written to the app's storage.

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

[§17](#17-known-gaps-and-drift) lists them for their own PRs.

### 12.5 Theme and design tokens

- **Wrapping.** `Auth0Theme(configuration = Auth0ThemeConfiguration.Default, darkTheme: Boolean? = null) { … }` wraps every library screen. Each public screen applies it from its `themeConfiguration` parameter (`UI-8`).
- **Reading.** Inside it, read tokens with `Auth0Theme.colors`, `.typography`, `.shapes`, `.dimensions`, `.sizes` and `.brand`. Outside it, `LocalAuth0Theme` throws.
- **Overriding.** `Auth0ThemeConfiguration(color, typography, shapes, dimensions, sizes, brand)` takes nullable groups. A `null` group uses the built-in one.
- **Dark mode.**
  - The library's screens call `Auth0Theme` without `darkTheme`, so they always follow the system. Only `Auth0Theme { }` itself takes `darkTheme`.
  - An app's colour set is used as-is in both modes. To force dark in a library screen, pass `Auth0Color.dark()`.
  - Foreground colours an app's colour set leaves `Unspecified` are filled from the built-in set that suits that set's surfaces: the dark set when `backgroundLayerBase` has a luminance below 0.5, otherwise the light one.
- **Material bridge.** A subset of the tokens is bridged into `MaterialTheme` colours, typography (not `helper` or `overline`) and shapes (not `none` or `full`). Other Material slots keep Material's defaults. Read Auth0 tokens through `Auth0Theme`, never `MaterialTheme`.

| Group | Tokens (defaults) |
|---|---|
| `Auth0Color` | background (`backgroundPrimary`, `…PrimarySubtle`, `…Inverse`, `…LayerTop`, `…LayerMedium`, `…LayerBase`, `…Error`, `…ErrorSubtle`, `…Success`, `…SuccessSubtle`, `…Accent`), border (`borderBold`, `borderDefault`, `borderSubtle`, `borderShadow`), text (`textBold`, `textDefault`, `textDisabled`, `textOnPrimary`, `textOnSuccess`, `textOnError`), foreground (`foregroundLinkPrimary`, `foregroundSuccess`, default `Color.Unspecified`). `light()` and `dark()` |
| `Auth0Typography` | `displayLarge`, `displayMedium`, `display`, `titleLarge`, `title`, `bodySmall`, `body`, `label`, `helper`, `overline`, in the Inter font. Text styles carry no colour |
| `Auth0Dimensions` (spacing) | `spacingXxs` 4, `Xs` 8, `Sm` 12, `Md` 16, `Lg` 24, `Xl` 32, `Xxl` 48 dp |
| `Auth0Sizes` | `buttonHeight` 56, `inputHeight` 68, `otpFieldWidth` 52, `otpFieldHeight` 60, `codeContainerHeight` 56, `iconSmall` 16, `iconMedium` 24, `iconLarge` 32, `padding` 16, `paddingLarge` 24. Added later, with defaults: `logoHeight` 40, `statusIcon` 44, `toastMinHeight` 56, `toastMaxWidth` 370 |
| `Auth0Shapes` | `none` 0, `extraSmall` 4, `small` 8, `medium` 12, `large` 16, `extraLarge` 24, `full` 100 dp |
| `Auth0Brand` | `logo` (Auth0's logo by default), `logoDescription`, `logoTint`. Only Auth0's own logo is tinted or named "Auth0" by default |

- If this table and a token's `default()` disagree, the code wins. Tests pin only some of the numbers (`Auth0ThemeTokensTest`, `Auth0ToastMessageTest`).
- detekt's `MagicNumber` rule skips `Auth0Sizes.kt`, `Auth0Dimensions.kt`, `Auth0Color.kt` and `Auth0Shapes.kt`, so design values belong there. Behaviour constants go in named properties (as in `ToastBehavior`) (`UI-1`, `UI-2`).

### 12.6 Toast

- **API:**
  - `Auth0Toast(message: String, modifier, style)` is the toast on its own.
  - `BoxScope.Auth0ToastHost(message: Auth0ToastMessage?, onDismiss, modifier, edge = Auth0ToastEdge.Top)` shows one over a screen. Call it last inside a `Box` that fills the screen.
  - `Auth0ToastMessage(text, style, edge, duration)` is the message. `Auth0ToastMessage(text, icon, edge, duration)` is the success style with another icon, or none.
  - Each message is a new toast (identity by id). Create it when something happens (`UI-8`).
  - `Auth0ToastStyle.Success` (the default, with a check) and `Auth0ToastStyle.Notice` (compact, no icon) are the built-in styles. Use `.copy(…)` for others, and `Auth0ToastIcon.Resource` / `Auth0ToastIcon.Vector` for icons. Colours are functions of `Auth0Color`.
  - Both composables read `Auth0Theme`: compose them inside `Auth0Theme { }`, or they throw (`Auth0Toast` at once; `Auth0ToastHost` when its first toast draws). The library's screens already apply it; an app's own screen needs its own.
  - `onDismiss` must clear the app's message, comparing it with the toast that went (`onDismiss = { gone -> if (toast == gone) toast = null }`). A message the app still holds shows again from the start after a rotation.
  - One toast shows at a time. A new message replaces the old one and starts the time again.
- **Timing** (the numbers live in `ToastBehavior`; change them there, with `ToastBehaviorTest`):
  - It rests 4 s, plus 1 s when the text takes a second line.
  - A message's own `duration` replaces that, kept between 0 and 60 s. Don't raise the cap, and don't add a toast that stays.
  - While a screen reader runs, it rests at least 6 s. The system's "Time to take action" can make it longer, never shorter.
  - A toast shows two lines at most.
  - Swiping toward its edge, or TalkBack's Dismiss action, dismisses it.
- **Structure:**
  - `ToastBehavior` holds the rules (pure).
  - `ToastPresenter` holds the life of a toast: timer, drag, replace, the screen leaving. It is main-thread only, guarded by id, and tested on a virtual clock.
  - `Auth0ToastHost` draws and forwards events. It also owns the rotation check and the system settings it passes in (`ToastSystemSettings.kt`); keep those few lines there, and add no rules to it.
  - A change to timing or lifecycle goes in the presenter, with a test, not in the host.
- **Use:**
  - Sentence case, no full stop.
  - Only for a step that needs no decision. Errors and anything the user must read or act on use inline errors or an error screen.
  - Set the message on the screen the user lands on.
  - A flow host that swaps screens (`SignupHost`) owns a toast meant for the incoming screen, so it outlives the swap.
  - The words must say what the icon says, because TalkBack doesn't read it.

---

## 13. Build and verify

Use JDK 17. Before you ask for review, **all** of these must pass from the repository root, the same as CI plus the sample app:

```bash
./gradlew :universal_components:assembleRelease   # the AAR builds
./gradlew :universal_components:lint              # abortOnError = true
./gradlew :universal_components:test              # all unit tests, debug and release variants
./gradlew detekt                                  # 0 issues (style, complexity, formatting)
./gradlew :app:assembleDebug                      # the sample app still builds against the library
```

- `:app:assembleDebug` proves the library builds only while `app/build.gradle` depends on `project(":universal_components")`. A local switch to the published AAR makes it prove nothing (and must never be committed, `SEC-9`).
- After you change public KDoc, also run `./gradlew :universal_components:dokkaHtml`. CI doesn't run Dokka; it first runs when a release is published, so a KDoc Dokka can't process would fail the release.

To run one test class while you work:

```bash
./gradlew :universal_components:testDebugUnitTest --tests "com.auth0.universalcomponents.feature.embedded.presentation.LoginFlowViewModelTest"
```

**What the gate doesn't check:**

- **R8.** No module minifies (`minifyEnabled false`), so no build here runs R8.
  - Rules for apps go in `consumer-rules.pro` (or `proguard/proguard-jetpack.pro`), never in `proguard-rules.pro`, which is not shipped.
  - A new type that the SDK reads with Gson, that is a navigation argument, or that is loaded by name needs a rule. Check it with a minified build of an app.
- **The published POM.** It lists only `implementation` dependencies, and silently drops any whose version can't be resolved. After a dependency change, read the generated POM (`generatePomFileForReleasePublication`).
- **Architecture.** No test checks imports ([§5](#5-rules-layering-lay)).

**Sample app:**

- Prerequisites: Node 20.12 or later, and the Auth0 CLI logged in (`auth0 login`) and pointed at the tenant (`auth0 tenants use <tenant-domain>`).
- Run `app/scripts` (`npm install`, then `npm run auth0:bootstrap <tenant-domain>`) to create the tenant resources. It writes real values into `app/src/main/res/values/strings.xml`; never commit them (`SEC-9`).
- In the repo, `app` depends on `project(":universal_components")`.
- For UI and flow changes, the build and tests being green is not enough: run the change on a device through the sample app before the PR is marked ready: on API 30 (minSdk) and the newest API you have, named in the PR's Test Configuration. An agent without a device says so in the PR (§16).

**detekt** (`config/detekt/detekt.yml`):

- It runs on `universal_components` main **and test** sources only. It doesn't check `app/` or the Gradle scripts.
- `detekt.yml` only overrides detekt's default config (`buildUponDefaultConfig = true`), so the default rules apply too (below the table).
- There is no baseline file (detekt or lint). Don't add one to get past a finding (`STY-4`).

| Rule | Limit |
|---|---|
| `TooManyFunctions` (class, file, object, interface) | 30, so at most 29. Enums keep detekt's default of 11. Private and overriding functions count. Tests are exempt |
| `CyclomaticComplexMethod` | 30, so at most 29 |
| `LargeClass` | 600 lines of code per class, so at most 599 (comments and blank lines not counted). Tests are exempt. `LoginFlowViewModel` is the closest |
| `LongMethod` | 100 lines of code in the body, so at most 99 (comments and blank lines not counted). `@Composable` functions are exempt |
| `LongParameterList` | 10 for functions and constructors, so at most 9 required parameters. Parameters with a default don't count. `override` functions and data-class constructors are exempt. **`@Composable` functions are not:** `ignoreAnnotatedParameter: ['Composable']` matches nothing, because `@Composable` sits on a lambda's type, not on the parameter |
| `ReturnCount` | 8 allowed; 9 fails |
| `MaxLineLength` | 140 allowed in main code; 141 fails. The formatting rule allows 200, and applies to tests too |
| `MagicNumber` | Off in `Auth0Sizes.kt`, `Auth0Dimensions.kt`, `Auth0Color.kt` and `Auth0Shapes.kt` (not `Auth0Typography.kt` or `Auth0Brand.kt`), tests, `@Composable`/`@Preview` code, property declarations and named arguments. `-1, 0, 1, 2` are always allowed |
| Formatting | 4-space indents; imports in IDEA order (all others A–Z, then `java.*`, `javax.*`, `kotlin.*`, then aliases); `NoUnusedImports` and `NoWildcardImports` on. Trailing commas are not checked |

Rules that fail **at** the number: `TooManyFunctions`, `CyclomaticComplexMethod`, `LargeClass`, `LongMethod`, `LongParameterList`. `ReturnCount` and `MaxLineLength` fail one above it.

detekt's default rules also fail the gate. For example:

- `NestedBlockDepth` (fails at depth 4), `ComplexCondition` (fails at 4 conditions), `ThrowsCount` (fails at 3 throws);
- `ForbiddenComment`: no `TODO:`, `FIXME:` or `STOPSHIP:`;
- `SwallowedException`, `TooGenericExceptionCaught`, `TooGenericExceptionThrown`, `PrintStackTrace`;
- `UnusedParameter`, `UnusedPrivateProperty`;
- `UseCheckOrError`, `UseRequire`;
- `MatchingDeclarationName`, `NewLineAtEndOfFile`;
- the ktlint rules: `NoTrailingSpaces`, `NoConsecutiveBlankLines`, `FinalNewline`, `Filename`, `Wrapping`, `ParameterListWrapping`, `ArgumentListWrapping`, `AnnotationOnSeparateLine`, `ModifierOrdering`, the `SpacingAround*` rules.

Rules that need type resolution (`VarCouldBeVal`, `UnsafeCast`, `UseRequireNotNull`, `InjectDispatcher`) don't run: `./gradlew detekt` is the plain task, with no classpath. Write code that would pass them anyway (no hard-coded `Dispatchers.IO`, `Default` or `Unconfined` in new code).

---

## 14. CI and release

### 14.1 CI (`.github/workflows/`)

| Workflow | Runs on | Does |
|---|---|---|
| `test.yml` (Build and Test) | PRs to `main`, pushes to `main`, merge queue, manual run | `:universal_components:assembleRelease`, `:universal_components:lint`, `clean :universal_components:test` |
| `detekt.yml` | Every push to a branch of this repo, merge queue, manual run. Not on `pull_request`, so run it yourself for a PR from a fork | `./gradlew detekt` |
| `sca_scan.yml` | PRs to `main` | Dependency scan (Snyk, via `auth0/devsecops-tooling`) |
| `release.yml` | Merge of a PR from a `release/*` branch, or by hand | RL scan of the release AAR, then publish |

- CI never builds `:app` and never runs Dokka. Both are on you ([§13](#13-build-and-verify)).
- The shared setup action (`.github/actions/setup`) installs JDK 17 (Temurin) and the Android platform-tools, sets up Gradle caching, and resolves dependencies with `./gradlew androidDependencies`.
- The composite actions in `.github/actions/` are `setup`, `get-version`, `get-prerelease`, `get-release-notes`, `tag-exists`, `maven-publish` and `release-create`. `maven-publish` validates the Gradle wrapper before publishing.
- Actions are pinned by commit SHA, except the reusable SCA workflow (`@main`).
- Dependabot updates **GitHub Actions only**, daily (`chore(deps)`). Kotlin, AGP, Compose, Auth0.Android and every other Gradle dependency are bumped by hand, in a PR whose task is the bump (§16, `DOC-1`, `API-2`).
- `CODEOWNERS` gives every path to `@auth0/project-dx-sdks-engineer-codeowner`.
- Test coverage (JaCoCo) is not run. Its step is commented out, and no build file applies the JaCoCo plugin, so the task doesn't exist.

### 14.2 Release

Releases have their own PR. Feature PRs never change `.version` or `CHANGELOG.md` (`DOC-2`).

1. Branch `release/<version>` from `main`. The branch name must be `release/` plus the exact text of `.version`: the workflow reads the release notes from that branch's PR, and fails without one.
   - The release tool (`.shiprc`) bumps `.version` and the version in `README.md`.
   - Add the `CHANGELOG.md` entry in the existing format: header with tag link and date, "Full Changelog" compare link, **Added** / **Fixed** lists with PR links and authors.
   - When a dependency changed since the last release, update its version in `NOTICE.md`.
2. Open a PR titled `Release <version>`. Its body is the release notes (the CHANGELOG entry). The workflow publishes the merged PR's body as the GitHub release text.
3. On merge, `release.yml` does the following:
   - runs the RL scanner on the release AAR;
   - stops if the tag already exists;
   - publishes to Maven Central, from the GitHub environment `release` (signed; `publishToSonatype closeSonatypeStagingRepository -PisSnapshot=false`); *(to check)* nothing in the repo releases the closed staging repository, so check whether the Central Portal needs a manual "Publish";
   - creates the GitHub release, marked pre-release when the version contains `beta` or `alpha`.
   - The tag and the release name are the bare version, with no `v`.
4. A manual run has no branch check: start it from `main`. It still needs the release PR for that version.

Any publish run without `-PisSnapshot=false` publishes `<version>-SNAPSHOT` (`gradle/versioning.gradle`). Only the Maven coordinates (and so the published file names) change: `BuildConfig.VERSION_NAME`, and so the telemetry user agent, and the AAR's `versionName` stay `<version>`. The built AAR has no version in its name (`universal_components-release.aar`).

The POM's metadata comes from `gradle.properties`. It must match `LICENSE` and the real default branch (`main`); today it doesn't ([§17.3](#173-docs-and-kdoc-that-are-not-true)).

---

## 15. Pull requests and the review checklist

A **maintainer** is a member of `@auth0/project-dx-sdks-engineer-codeowner`, the team that `.github/CODEOWNERS` gives every file to.

### 15.1 Opening a PR

**Branches and titles:**

- Branches are `feature/<name>`, `fix/…` or `bugfix/…` (both in use), `docs/…`, `refactor/…`, and `task/…` for chores and tooling; releases are `release/<version>`.
- PRs are squash-merged. The commit subject is the PR title (with a single commit, that commit's subject), and the body is every commit message in the PR, so keep each one clean (`PAR-5`). Write the title as one plain sentence, e.g. "Create a passkey at the end of sign-up".
- A stacked PR says "Stacked on #N".

**Description.** Use `.github/PULL_REQUEST_TEMPLATE.md` and fill every section, with its headings as they are:

- **Description**;
- **Type of Change** (tick "Breaking change" for anything `API-2` lists);
- **References**: links that support the change (ticket, issue, design);
- **Testing**: tick Unit tests, Manual testing and Sample app testing as done, and fill in Android version(s) and Device(s);
- **Screenshots (if appropriate)**: always for a UI change;
- **Checklist**.

Inside Description, say:

- **what it adds**, in user terms;
- **the failure paths**, and where each error shows;
- **public API** added or changed (`API-2` if breaking);
- **docs** changed (EXAMPLES.md);
- **visual changes for every app**, as a line "For the release notes";
- **deliberate behaviour differences**, if any (`PAR-3`);
- **"Please look at"**: where a reviewer's attention is most useful.

A good example of a Description: #92 (a feature across every layer). It dropped the References, Testing and Screenshots sections; the template needs them. A release PR is the one exception: its body is the release notes (#93, [§14.2](#142-release)).

### 15.2 Review checklist

Authors run it before asking for review; reviewers use it while reviewing.

- [ ] **Why does it exist?** Every new type, flag, lambda and state has one clear purpose; nothing duplicates an existing one (`STA-4`, `STY-1`).
- [ ] **Faithful to the SDK.** Errors and steps follow what the SDK returns; nothing is re-modelled (`ERR-1`).
- [ ] **Sealed states.** No impossible combinations, no derivable flags, errors in the state (`STA-1`).
- [ ] **Layers.** `domain/` has no UI; only `data/` reads SDK answers; one `EmbeddedAuthSteps` per session; MFA never imports the login outside its screens; sign-up never touches the login's session; `MyAccountAPIClient` only from `MyAccountProvider` (`LAY-1`…`LAY-7`).
- [ ] **One request at a time,** enforced in one place; second taps dropped; `CancellationException` rethrown (`CON-1`…`CON-3`).
- [ ] **Who else calls it concurrently?** For every shared resource (`CON-2`).
- [ ] **Main thread and time.** Main-thread types called from the main thread; waits measured on a `TimeSource`; server timing clamped (`CON-5`…`CON-7`).
- [ ] **Passkey sheet** goes through `answerSheet`, started `UNDISPATCHED`; no `Activity` in a ViewModel (`CON-8`, `SEC-10`).
- [ ] **Events and state.** One-shot outcomes are events; what a redraw must keep is state; the ViewModel key lists every input that restarts the flow (`STA-3`, `STA-5`).
- [ ] **What exactly failed?** For every retry: check again, don't send again; and where Try again leads (`ERR-4`, `ERR-5`).
- [ ] **Errors.** The cause is kept, and logged once at its feature's place; no SDK or developer text on screen (`ERR-2`, `ERR-3`).
- [ ] **Server values clamped,** and server text never shown except per `SEC-5` (`CON-7`).
- [ ] **Secrets.** Nothing sensitive in logs or `toString`, with tests (`SEC-1`, `SEC-2`, `TST-8`).
- [ ] **Data on screen and at rest.** Masked identifiers only; passwords and recovery codes in memory only; a shown password and a new recovery code behind `SecureWindow`; nothing stored (`SEC-4`, `SEC-6`…`SEC-8`).
- [ ] **No enumeration** (`SEC-3`).
- [ ] **Late answers** for a screen the user left are dropped (`STA-2`, `CON-4`).
- [ ] **Back** behaves per the tables, and waits while busy (`UI-4`).
- [ ] **Tokens, strings, shared components.** No literal; no token default changed; a new token last with a default; every resource prefixed (`UI-1`, `UI-2`, `UI-5`, `LAY-8`).
- [ ] **UI parts.** Progress on the tapped control; one toast; `stepTransition`; Compose basics; the accessibility that exists is kept (`UI-3`, `UI-6`…`UI-9`).
- [ ] **Same behaviour as iOS;** Android-idiomatic inside; "iOS" named only where `PAR-5` allows (`PAR-1`…`PAR-5`).
- [ ] **Words.** "Additional step" and "eligible factors", never "second factor" (`STY-8`).
- [ ] **Public API** minimal, documented, growing without breaking; manifest still empty; no raised requirements (`API-1`…`API-9`).
- [ ] **Tests** for every new branch, ordering case and session loss; the existing stack only; set up as `TST-3`…`TST-5` say; no real time; a compatibility test for public growth; no weakened test (`TST-1`…`TST-11`).
- [ ] **Docs.** EXAMPLES.md and KDoc still true; snippets compile; PR text matches the code's names (`DOC-1`, `DOC-3`, `STY-6`).
- [ ] **Release files untouched.** No `.version`, `CHANGELOG.md` or README version change (`DOC-2`).
- [ ] **This file.** `AGENTS.md` updated if a rule, flow, public API, helper or command changed ([§18](#18-keeping-this-file-true)).
- [ ] **Scope and style.** Nothing unrelated; no new tooling; no detekt suppressions, baselines or threshold bumps; trailing commas and named arguments in new multi-line calls; names follow the conventions (`STY-2`…`STY-5`, `STY-7`).
- [ ] **Nothing local staged.** No tenant values, no switch of the sample to the published AAR, no `local.properties` (`SEC-9`).
- [ ] **Gate green** ([§13](#13-build-and-verify)); UI changes run on a device.

### 15.3 Reviewing

- Read the PR description against [§15.1](#151-opening-a-pr), then open the [§12](#12-feature-guides) guide for the area.
- Run the quick checks below, then walk the checklist. Check the tests against `TST-2` and `TST-6`.
- Cite the rule ID in each comment, and mark it **must fix** (a rule or a defect), **should fix**, or **nit**.
- Don't ask for a fix to a [§17](#17-known-gaps-and-drift) item the PR doesn't touch (`STY-2`).
- Don't ask for a user-facing change that iOS lacks (`PAR-3`). Ask for it on both platforms instead.

### 15.4 Quick checks

Each gives the stated result on `main` today. A PR that changes the result says why.

```bash
M=universal_components/src/main/java/com/auth0/universalcomponents
grep -rln "EmbeddedAuthClient(" $M        # only di/UniversalComponentsModule.kt   (LAY-3, CON-1)
grep -rln "MyAccountAPIClient(" $M        # only data/MyAccountProvider.kt         (LAY-7)
grep -rnE 'println\(|printStackTrace|android\.util\.Log' $M | grep -v utils/logging/Logger.kt     # nothing (SEC-1)
grep -rln "import com.auth0.universalcomponents.feature.embedded" $M/feature/mfachallenge \
  | grep -v /presentation/screens/        # nothing                                (LAY-4)
grep -rnE 'import com\.auth0\.universalcomponents\.feature\.embedded\.(presentation\.(LoginFlowViewModel|LoginState|LoginRenderingHost)|data\.repository|domain\.)' \
  $M/feature/embedded/signup              # nothing                                (LAY-5)
grep -rlE 'import (androidx\.compose|android\.content|androidx\.annotation\.StringRes|com\.auth0\.universalcomponents\.R$)' \
  $M/domain $M/feature/embedded/domain $M/feature/embedded/signup/domain $M/feature/mfachallenge/domain   # nothing (LAY-1)
find $M -name '*ViewModel.kt' -o -name '*Reducer.kt' -o -name 'MfaEngine.kt' | xargs grep -lE 'import android\.(content|app)\.'   # nothing (LAY-6)
grep -rln "import androidx.credentials" $M | grep -v -e utils/CredentialManagerUtil.kt -e Auth0UniversalComponents.kt \
  -e ui/passkeys/PasskeyViewModel.kt      # nothing                                (LAY-8, CON-8)
grep -rlE 'CredentialsManager|SharedPreferences|DataStore|KeyStore' $M/feature $M/data/embeddedauth   # nothing (SEC-8)
grep -rnE '[0-9]\.(dp|sp)\b|\bColor\(0x' $M/feature $M/presentation/ui/flow   # only the literals in §17.5 (UI-1)
grep -rhoE 'R\.string\.[a-z0-9_]+' $M/feature $M/presentation/ui/flow | sort -u \
  | grep -vE '^R\.string\.(embedded_login_|embedded_entry_|embedded_signup_|auth0_mfa_|auth0_toast_)'   # only the four in UI-5
grep -rniE '\bios\b' $M universal_components/src/test universal_components/src/main/res   # nothing (PAR-5)
grep -rn "@Suppress" $M | wc -l           # 12: the STY-4 list                     (STY-4)
grep -rn "Thread.sleep" universal_components/src/test     # nothing                (TST-7)
git diff --cached --name-only | grep -E 'strings.xml|app/build.gradle|libs.versions.toml|local.properties'   # nothing (SEC-9)
```

---

## 16. Working agreement for AI agents

- **NEVER commit, push (force-push included), rewrite history, open, merge, close, comment on, review or approve a PR or issue, create tags, or publish anything unless you are asked to,** each time. Making a branch when asked is not permission to commit to it.
- **Don't edit these unless the task is about them:**
  - `config/detekt/detekt.yml`;
  - `.github/`;
  - `.version`, `CHANGELOG.md`, `.shiprc`;
  - Gradle plugin and dependency versions;
  - the R8 rules shipped to apps (`universal_components/consumer-rules.pro`, `proguard/`), unless your change adds a type that needs a keep rule ([§13](#13-build-and-verify), `API-2`);
  - the publish and version files (`gradle.properties`, `gradle/maven-publish.gradle`, `gradle/versioning.gradle`, `gradle/wrapper/`).
- **Stage files by name.** Never `git add -A`, `git add .`, `git add -u`, `git commit -a` or `git commit -am`. **NEVER stage** `app/src/main/res/values/strings.xml` with real tenant values, a local switch of `app/build.gradle` or `gradle/libs.versions.toml` to the published artifact, or `local.properties` (`SEC-9`).
- **Read before you write:**
  - this file's section for the area;
  - the KDoc of the files you touch;
  - the tests that cover them.
  - When the expected user-facing behaviour is unclear, check `auth0/ui-components-ios` `main` and ask. Don't guess. If you can't reach it, say so.
- **Claude Code reads this file only when there is no `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` in the working directory or above.** If you add one, put `@AGENTS.md` in it. Keep every `@name` in this file inside backticks: Claude Code imports a bare `@path`.
- **Run the gate ([§13](#13-build-and-verify)) before you say a change is done,** and report failures as they are, with the output.
- **Report what you didn't do:** skipped steps, device checks you couldn't run, known differences.
- **When a review comment or a spec conflicts with a rule here,** say so with the rule ID rather than silently picking one. Push back only with verified facts; phrase unverified points as questions.

**Common mistakes:**

- Throwing from an embedded repository. Return a `Result` or a typed failure; only `CancellationException` is thrown (`CON-3`).
- Logging a typed value, or a state, intent or model with its default `toString` (`SEC-1`, `SEC-2`).
- A literal `dp`, `sp` or `Color` in an embedded screen (`UI-1`), or a new unprefixed string or `ic_*` drawable (`UI-5`).
- Writing "iOS" in a comment, KDoc, string or commit message (`PAR-5`).
- A `runCatching` that swallows cancellation (`CON-3`).
- A retry tested only against a client that never loses its session. It passes while the real SDK fails (`TST-6`).
- Reading `Auth0UniversalComponents` in a preview or test. It throws until `initialize` runs. Pass fakes, or `ResolvedMfaMessages.from(context)` for words (`TST-4`).
- Building an `Auth0ToastMessage` bare while composing (`UI-8`).
- Calling a main-thread class ([§3.6](#36-threading-lifecycle-and-process-death)) from another thread (`CON-5`).
- Fixing a detekt finding with `@Suppress`, a baseline or a raised threshold (`STY-4`).
- Renaming a string that EXAMPLES.md tells apps to override (`API-7`).
- Adding a value for a new method or kind and missing a helper that falls back to email words silently ([§12.1](#121-embedded-login-first-factor)).
- Copying a My Account pattern into new code ([§12.4](#124-my-account)).
- Fixing a [§17](#17-known-gaps-and-drift) item in passing (`STY-2`).
- Staging a local tenant value or the sample's switch to the published AAR (`SEC-9`).

---

## 17. Known gaps and drift

Facts found when this file was last checked in full against the code (the line at the end of [§18](#18-keeping-this-file-true)).

- **Don't copy these patterns, and don't fix them in passing (`STY-2`).** Each fix is its own PR, and `PAR-3` applies to anything a user sees.
- When one is fixed, remove it from this list in the same PR.
- This list describes the code today. A rule in §4–§11 always wins over an entry here.
- Items marked *(to check)* were found by reading code, not by running it.
- **Security and privacy gaps are never listed here** ([§17.2](#172-privacy)).

### 17.1 Behaviour and correctness

- The login starts the passkey sheet with a plain `launch` (`LoginRenderingHost.kt`), not `CoroutineStart.UNDISPATCHED` as `SheetAnswer.kt` asks and sign-up does.
  - If the scope ends before the coroutine runs, no answer arrives.
  - The login then stays "using a passkey", which counts as busy, so Back and taps are blocked.
- When the app's `onAuthenticated` throws, the library doesn't catch it. It ends the library's own event collector, so the exception goes up through Compose, and the state is already `Authenticated`. The iOS app ends the sign-in as "couldn't be saved" (`CredentialsNotSavedError`; `MfaError.credentialsNotSaved` for MFA); this one has no such case. Raise it for both platforms (`PAR-3`).
- *(to check)* After the last step of a sign-in or sign-up, the server issues a code and the SDK clears its session before it asks for the tokens. A lost connection or 5xx on that token request is mapped as retryable (the login's `canRetryStep`; sign-up's "Try again" when no passkey was sent), but the retry finds no session and ends.
- *(to check)* An Auth0 Action that denies a login may arrive as `AccessDenied` with a bare token as its description (`denied`), and `serverDescription` would show that token. The SDK carries the Action's own message in `customErrorMessage` (beta.6 and later), but the library does not read it yet.
- *(to check)* MFA's Resend shows no progress on its control (`UI-3`): the push Resend button disappears while it goes out, and the code Resend is only disabled.
- Passkeys the server didn't take at sign-up (refused, or made while the sign-up was left or lost its connection) stay in the user's credential provider. The library never removes them (EXAMPLES.md says so). Fixing it is a user-visible change (`PAR-3`).
- My Account:
  - A passkey factor in the methods list throws, if `/me/factors` ever returns type `passkey`. `toAuthenticatorUiModel()` throws for `PASSKEY` (`presentation/ui/utils/Extensions.kt`), and nothing catches it in `AuthenticatorMethodsViewModel`.
  - The OTP screen shows no spinner and no disabled button while verifying, because the loading check reads `enrollingAuthenticator` only (`OTPVerificationScreen.kt`).
  - `TokenManager` has no lock around a fetch, so concurrent cache misses can each call the `TokenProvider`.
  - `MyAccountProvider` swaps the user agent on the app's `Auth0` object without `try/finally`.
  - `mfaRecoveryHandler` wraps Universal Login in `safeCall`, which only catches `Auth0Error`. A cancelled login (`AuthenticationException`) is not caught there.
  - `PasskeyViewModel` wraps every `Auth0Error` in `Unknown`, so a passkey-path `MfaRequired` never reaches step-up.
  - `PasskeyViewModel.enrollPasskey` doesn't catch a `SerializationException` from decoding, or the `IllegalStateException` that `createCredential` throws for an unexpected answer. Either is uncaught in `viewModelScope`.

### 17.2 Privacy

Not listed in this file. This repository is public, and `SEC-11` sends security and privacy problems through Auth0's [Responsible Disclosure Program](https://auth0.com/whitehat), never through public issues, PRs or this file. Maintainers track them privately. A PR that fixes one describes the fix, not the hole.

### 17.3 Docs and KDoc that are not true

**README.md:**

- It shows `MFAComponent()`; the composable is `AuthenticatorSettingsComponent()`.
- Its `CustomTokenProvider` overrides `getAccessToken()`, which `TokenProvider` doesn't have.
- It describes the library as "building blocks for MFA enrollment and verification"; its Features list, and the sample app's "What You'll See", have no embedded login, sign-up or passkey.
- `[API Documentation](#)` is a placeholder link.

**EXAMPLES.md:**

- Its `CustomTokenProvider` repeats `scope: String? = null` on an `override`, which doesn't compile (a default belongs on the interface only).
- "Dark Mode" Option 1, `Auth0Theme(darkTheme = true) { … }` around a library screen, does nothing: the screen applies its own theme. Option 2 (`Auth0Color.dark()`) works.
- "Sign up with a Password" says Create account "is on once every rule is met"; it also needs a non-empty password.
- The "Say Account created" and Toast snippets show `Auth0ToastHost` with no `Auth0Theme` around it, and don't say it needs one.
- "Flow Behaviour" says MFA ignores Back only while a push or code is sent again or a code is checked. It also waits while the new recovery code is confirmed (its own MFA section says so).
- Headless MFA says `stream.step` is `null` "after it ends"; after an error ending it is the error step until the user leaves or signs in.
- Four places say "second factor", the words `STY-8` avoids.
- Support links to `github.com/auth0/universal-components-android/issues`; the repository is `auth0/ui-components-android` (a redirect works today).

**Login KDoc:**

- `EmbeddedLoginPreference`: "a phone number is offered its code only for now", and "for an email address". Phone + password is enabled, and the preference applies to a phone number too.
- `EmbeddedLoginScreen`: "Embedded login with an emailed code", and `[preference]` "for an email address". Its `onAuthenticated` KDoc doesn't say "main thread", "once" or "not caught" (`API-5`).
- `LoginFlowViewModel` lists a phone as "a code" only (no phone password). `LoginOption.PhoneOtp` says "by text message"; voice exists.
- `LoginFlowViewModel` has no main-thread line, unlike `SignupViewModel`, `MfaEngine` and `ToastPresenter` (`CON-5`).
- `EmbeddedLoginRepositoryImpl` class KDoc: "every … Try again opens a new session". Try again on a code or password check stays on the session while the server still holds it.
- `LoginState`: `Mfa` / `AwaitingApp` are equal "when they hold the same engine". As data classes, they also compare `identifier` and `method`.
- A comment in `EmbeddedLoginRepositoryImpl.identify` calls a rejected identifier fixable by the user, but `InvalidIdentifier` shows full screen (tested so).
- `LoginRenderingHost` KDoc ("unless the app draws MFA itself") and its comment on the secured window ("a headless app, which draws no MfaHost"): `MfaHost` is placed for headless apps too.

**Shared KDoc:**

- `getPasskey`: "this runs in a ViewModel's scope". In the login it runs in the composable's scope.
- `EmbeddedAuthSteps` names only the first-factor and MFA repositories (sign-up uses it too, with its own client), and calls `answerOf` "the only place an exception is caught" (`CON-3` lists the others).

**MFA KDoc:**

- `MfaContract.ChooseFactor`: "Shown only when there is more than one". From round 2 it shows with one.
- `MfaState.SendingChallenge`: "with one factor, a loading screen shows". Round 2 with one factor keeps the list, with a busy row.
- `MfaCommand.CancelChallengeWork`: a call on its way "is heard like any other". Its answer is dropped (`CON-2`).
- `MfaReducer` class KDoc omits that a rejected push and a non-network check failure also count after leaving.
- `MfaPresentation.Headless`: "Nothing is drawn by the library". It draws the wait for the app and the `NoEligibleFactors` screen. `MfaHost` says in one place that the host isn't placed for a headless app; it is.
- `MfaStepStream`, `MfaEffect` and `MfaHost` say the sign-in goes back to "email entry". It goes to the first screen, which may be phone or username.
- `MfaError.Network`: "a resend … keeps its screen". A failed push resend ends MFA.
- `MfaMessages` promises `auth0_mfa_<group>_<key>` names, but the phone descriptions are `auth0_mfa_phone_challenge_description_ending_in`, `…_description_hidden`, `…_description_voice_ending_in` and `…_description_voice_hidden`.
- `MfaFactorId`: "Which kind of second factor" (`STY-8`).
- The public types `API-3` lists as having no `else` line lack it (`MfaStep` has it only in the plain file-header comment, which Dokka skips). `MfaConfiguration` and `MfaScreens` lack the "build it once" line (`API-6`).

**Sign-up KDoc:**

- `EmbeddedSignupScreen` Back KDoc names only code and delivery screens. The password and passkey screens return to the entry too.
- `SignupContract`: "Back and Edit keep what was typed and send nothing". With a single identifier, Continue after Back sends it again ([§12.2](#122-embedded-sign-up)).
- `SignupState.Failed` says its error is "never one the user can fix on a field". Some branches store a Fixable error there, drawn with generic words.

**Theme, toast and My Account KDoc:**

- `Auth0Theme` KDoc example uses `Auth0Color.light().copy(primary = …)`, but there is no `primary` field.
- `Auth0Theme.Values` is "Internal implementation detail" but public.
- `Auth0Color` KDoc mentions "Material3 bridge colors" and `Auth0Shapes` KDoc mentions "Default/Minimal … Rounded" variants; neither exists.
- `Auth0Toast` and `Auth0ToastHost` KDoc doesn't say they need `Auth0Theme` above them (`UI-8`).
- `Auth0UniversalComponents.initialize`, `TokenProvider` and `DefaultTokenProvider` have no KDoc (`API-9`).
- `MFAEnrolledItemViewModelFactory`: "Factory for creating MFAEnrolledItemViewModel" (the ViewModel is `EnrolledAuthenticatorViewModel`).
- `DeleteAuthenticationMethodUseCase`: "Fetches token and calls repository" (the repository fetches the token).
- `MyAccountRepositoryImpl`: "using provided access token" (its functions take a scope).
- `GetEnrolledAuthenticatorsUseCase`: "Returns only confirmed methods" (passkeys aren't filtered by confirmation).

**`@JvmOverloads`:** the `MfaStep` promise can't cover models with a value-class parameter (`MfaFactorStep`, `Row`), whose constructors are mangled.

**Build and release files:**

- `gradle.properties` publishes `POM_LICENCE_NAME=The MIT License (MIT)` and a `…/master/LICENSE` URL that returns 404. `LICENSE` is Apache 2.0, and the default branch is `main`.
- `NOTICE.md` hasn't been updated since May 2026: it lists `com.auth0.android:auth0` 3.10.0 (the catalog has a 5.0.0 beta) and `androidx.credentials` 1.3.0 (the catalog has 1.5.0).
- `release.yml`'s last step echoes "Tagged as v$VERSION", but the tag has no `v`.

### 17.4 Public by accident

No `explicitApi()`, so these are public without being meant for apps:

- `UniversalComponentsModule` and the four My Account `*ViewModelFactory` classes;
- `TokenManager`, `MyAccountProvider`, the repository implementations and interfaces, all use cases;
- domain models, `Auth0Error`, `Result`, `EmptyResult`, `Result.onSuccess` / `onError`, `safeCall`;
- `ResultError`. It is a supertype of the public `MfaError`, so it can't become `internal` without changing `MfaError`'s signature;
- `DispatcherProvider(Impl)`;
- the My Account ViewModels and their UI state;
- `UiError`, `UiUtils`, `MenuItem`, `MenuAction`, `AuthenticatorRoute`, `Country`;
- `CircularLoader`, `SnackBar`;
- `mfaRecoveryHandler`, `createCredential`, `DateUtil`, `ValidationUtil`;
- `Auth0Theme.Values`, `interFamily`;
- the generated `BuildConfig` (`buildConfig = true`).

Making any of them `internal` is a breaking change (`API-2`).

### 17.5 Code health

**Unused or never reached:**

- `DispatcherProvider` (`domain/`), `DispatcherProviderImpl` (`helper/`) and the test helper `TestDispatcherProvider` (`src/test/…/helpers/`) are unused.
- `Auth0UniversalComponents.context`, `TokenProvider.saveApiCredentials` and `BuildConfig.LIBRARY_NAME` are never read or called.
- `AuthenticatorRoute.PasskeyEnable` and `PasskeyEnableScreen` are never navigated to.
- `MfaExit.Close` and `MfaError.PresentationUnavailable` are never produced, only matched. `Row.subtitle` is always null. `LoadingModel.cancel` is set for headless apps, but the standard loading screen ignores it.
- `SnackBar` is deprecated, with no callers.
- `ExampleUnitTest` is a template placeholder.
- String resources referenced nowhere (30 today: the old My Account enrollment, QR and copy strings), and the drawable `ic_security_keys`.

**Duplicates and mismatches:**

- The code length 6 is written three times: `CODE_LENGTH` in `LoginCodeField.kt`, a private one in `MfaReducer`, and literals in My Account's `OTPVerificationScreen`.
- `Context.findActivity()` exists twice: `utils/ContextUtil.kt` and `toast/ToastSystemSettings.kt`.
- The digit checks differ. Unicode `isDigit` is used in `forDisplay`, `hasDigits`, `SignupMenu`, and the phone-number filters in `LoginPhoneScreen` and `SignupFormScreen`, which pass such digits on unchanged. ASCII is used in `isAsciiDigit`, `toAsciiDigits`, `endingDigits` and `EmbeddedLoginRepositoryImpl.showsDigit`. `showsDigit` and `SignupMenu` decide the same thing ("does the server show any digit?") the two different ways.
- Disabled alpha is 0.38 in `GradientButton` (behind every `FlowPrimaryButton`), 0.4 in most embedded components, and 0.5 in `EntryAccountLinkRow`.
- `LoginFlowViewModel` doesn't pass its `timeSource` to `MfaEngine`.

**Literals, sizes and names** (`UI-1`, `UI-5`, `UI-9`):

- In embedded components: the loader size and stroke in `LoginAlternativeButton`, `EDIT_TARGET = 48.dp` in `LoginIdentifierRow`, the flag emoji size in `LoginPhoneScreen`, `HAIRLINE = 1.dp` in `FlowSurface`, `FontFamily.Monospace` and a few `FontWeight` overrides.
- In the shared My Account components the embedded screens draw through: raw colours, sizes and alphas in `GradientButton`, `OTPInputField` and `CircularLoader`.
- Toast motion constants are plain `dp` properties (`ToastElevation`, `slideDistance`, `swipeDismissDistance`).
- Fixed heights remain in `LoginAlternativeButton`, `LoginNavigationBar` and `LoginIdentifierRow`.
- My Account has many raw colours, sizes and hard-coded English words (`UiUtils`, `Extensions.kt`, `OTPVerificationScreen`, `QREnrollmentScreen`, `RecoveryCodeEnrollmentScreen`, `TopBar`).
- Unprefixed resources that an app's own can replace, or be replaced by: generic My Account strings (`remove`, `loading`, `dismiss`, `enable`, `search` and others), the `ic_*` drawables, and the `inter*` fonts.

**Eager SDK client:** `provideLoginFlowViewModelFactory` builds its `EmbeddedAuthClient` as soon as the factory is created. A new composition, such as after a rotation, builds one that is thrown away. Sign-up's factory is lazy.

**No automated layering check** ([§5](#5-rules-layering-lay)). A detekt `ForbiddenImport` rule would need no new tool; suggest it to a maintainer (`STY-3`).

**Tests:**

- A private `Journey` helper is copied, near-identical, into four sign-up test files.
- A private `VirtualTimeSource` is copied into `SignupViewModelTest` and `LoginFlowViewModelTest`, with different `sleep()` signatures.
- No shared session-aware fake client exists; each repository test builds the lost session by hand (`TST-6`).
- `TokenManagerTest` and `MyAccountProviderTest` call `mockkObject(Auth0UniversalComponents)` and never undo it (`TST-4`).
- The `toString` overrides listed in `SEC-2` as untested have no test.
- `MfaEmailWordsTest` uses the row id `email-6`; the real format is `email:6`.
- Comments in `MfaContract` and `MfaReducer`, and tests (`MfaReducerTest`'s "as the PRD says", `SignupFlowControlTest`, `SignupPasskeyTest`'s "scenario 19/20/21" names), cite the PRD and its scenarios, which are not in this repository.

---

## 18. Keeping this file true

Update `AGENTS.md` **in the same PR** when the PR:

- adds or changes a rule, or makes an exception to one;
- adds, renames or changes public API, a public default, or a callback contract;
- changes a flow's behaviour: screen order, Back, where an error shows, Try again, timings;
- adds or changes a shared component, test helper or fake;
- changes the build, the toolchain versions, CI, or the release steps;
- adds, removes or moves a `@Suppress`, or changes any other number quoted here (the quick checks in [§15.4](#154-quick-checks), the counts in §17.5);
- fixes an item in [§17](#17-known-gaps-and-drift) (remove it) or finds a new one (add it; a security or privacy gap goes to the private process instead, §17.2).

Reviewers check this as part of the checklist ([§15.2](#152-review-checklist)). Keep entries short and factual, and name files and types so they can be checked.

- **Rule IDs are stable.** Never renumber or reuse one. To retire a rule, leave its line as `- **XXX-n. Retired.** See YYY-m.`
- Keep the hard rules and the gate inside the first few thousand characters: some tools read only the start of a long file.

When someone checks the whole file against the code again, they update the line below with the date and the commit of `main` they checked. Don't write a version number here: read `.version`.

*Last checked in full against `main` on 2026-12-15, then updated for the move to Auth0.Android beta.6.*
