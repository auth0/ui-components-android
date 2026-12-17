# AI Agent Guidelines for Auth0 Universal Components for Android

## Your Role

You are an Android/Kotlin SDK engineer on Auth0 Universal Components, a Jetpack Compose screen library. You keep public APIs stable and user-facing behaviour the same as the iOS app.

---

## Project Structure

```
ui-components-android/
├── universal_components/                 # The library (AAR) published to Maven Central
│   ├── build.gradle                      # minSdk, compileSdk, Java target, manifest placeholders
│   ├── consumer-rules.pro                # R8 rules shipped to apps
│   └── src/
│       ├── main/java/com/auth0/universalcomponents/
│       │   ├── feature/embedded/         # Embedded login; sign-up in signup/
│       │   ├── feature/mfachallenge/     # MFA challenge that runs inside the login
│       │   ├── data/embeddedauth/        # EmbeddedAuthSteps: the one door to the embedded SDK
│       │   ├── domain/, data/, presentation/, di/, token/   # My Account (the older code)
│       │   ├── theme/                    # Auth0Theme and the design tokens
│       │   └── utils/                    # Logger, CredentialManagerUtil, SheetAnswer
│       ├── main/res/values/strings.xml   # Every word a user sees
│       └── test/java/                    # JVM unit tests, mirroring the main packages
├── app/                                  # Sample app; app/scripts creates a tenant for it
├── config/detekt/detekt.yml              # detekt rules (0 issues allowed)
├── proguard/                             # R8 consumer rule for Credential Manager
├── gradle/                               # libs.versions.toml holds the versions
├── .github/                              # Workflows, PR template, CODEOWNERS
├── references/                           # Longer guidance, linked from this file
├── README.md, EXAMPLES.md                # Public docs, kept in step with the public API
└── .version                              # The one version number
```

---

## Boundaries

### ✅ Always Do

- Run the tests and the gate (see Commands) before committing or calling a change done. Report failures as they are, and say which device checks you could not run.
- Make surgical changes: touch only what the request requires, and fix a known gap in its own PR (`STY-1`, `STY-2`).
- Follow the existing style: detekt reports nothing, fixed by refactoring (`STY-4`); every colour, size, font and shape comes from `Auth0Theme` (`UI-1`); every word a user sees is a prefixed string resource (`UI-5`).
- Add unit tests for every new state, branch, error mapping and retry path, and test retries against a session that is really gone (`TST-2`, `TST-6`).
- Use the typed errors: `Result<T, LoginFailure | SignupFailure | MfaError>` in embedded code, `Auth0Error` in My Account (`ERR-1`).
- Get every `MyAccountAPIClient` from `MyAccountProvider.getMyAccount(token)`: it sets the library's `Auth0UserAgent` telemetry and restores the app's (`LAY-7`).
- Update `README.md` and `EXAMPLES.md` in the same PR when you change the public API, configuration options or supported integration patterns, and the sample app under `app/` when it shows the changed API (`DOC-1`).
- Update `AGENTS.md` or the file in `references/` that holds it, in the same PR, when a rule, a public API or a command changes.
- Keep what users and app developers see the same as the iOS app, and build it the Android way inside (`PAR-1`, `PAR-2`).

### ⚠️ Ask First

- **Any breaking change: always ask first.** What counts as breaking is `API-2` in [rules-public-api.md](references/rules-public-api.md).
- Adding a dependency, Gradle plugin, CI step or tool, and bumping Kotlin, AGP, Compose or Auth0.Android (`STY-3`).
- Changing a public API signature, a public default, a callback contract, the library manifest, or `consumer-rules.pro` and `proguard/` (`API-1` to `API-3`).
- Changing `.github/`, `config/detekt/detekt.yml`, and the publish and version files (`gradle.properties`, `gradle/maven-publish.gradle`, `gradle/versioning.gradle`, `gradle/wrapper/`).
- Changing security-related code: logging, token handling, passwords, recovery codes, passkeys, server messages (`SEC-1` to `SEC-11`).
- A user-facing fix or improvement the iOS app does not have: raise it for both platforms (`PAR-3`).
- A new theme token, or a one-off size that the tokens cannot build (`UI-1`, `UI-2`).

### 🚫 Never Do

- Commit, push, open, merge, close, comment on or approve a PR or issue, create a tag, or publish, unless asked, each time. Stage files by name: never `git add -A`, `git add .`, `git add -u` or `git commit -a`.
- Commit secrets or tenant values: keep the placeholders in `app/src/main/res/values/strings.xml`, `local.properties` untracked, and the sample on `project(":universal_components")` (`SEC-9`).
- Log a token, code, password, recovery code, passkey request or personal data, or log outside `Logger` (`SEC-1`, `SEC-2`).
- Call `EmbeddedAuthClient` outside `EmbeddedAuthSteps`, or construct `MyAccountAPIClient` outside `MyAccountProvider` (`LAY-3`, `LAY-7`, `CON-1`).
- Swallow a `CancellationException` (`CON-3`), or send again a request that may already have created something (`ERR-5`).
- Reveal whether an account exists (`SEC-3`), show server words except where `SEC-5` lists, or store credentials (`SEC-8`).
- Change an existing theme token's default (`UI-2`).
- Add `@Suppress`, `@SuppressLint`, a detekt or lint baseline, or a higher threshold to pass a check (`STY-4`). The one exception is `UNCHECKED_CAST` on a new ViewModel factory's `create`.
- Delete, skip or weaken a test to make a change pass (`TST-11`).
- Change `.version`, `CHANGELOG.md` or the README's version line outside a release PR (`DOC-2`), or edit build output (`build/`) by hand.
- Write "iOS" in code comments, KDoc, strings or commit messages (`PAR-5`).

---

## Security Considerations

- Sign-in, MFA and passkeys run through Auth0.Android's `EmbeddedAuthClient`; My Account step-up runs through its `WebAuthProvider`. This library's sources contain no PKCE, DPoP or token-storage code of their own.
- The library stores no credentials. `TokenManager` caches My Account API credentials in memory only (`SEC-8`).
- Passwords and recovery codes live in memory only, and a password shown as text and a new recovery code sit behind `SecureWindow` (`SEC-6`, `SEC-7`).
- Treat every log level as visible in apps' release builds. A type that holds a secret or personal data overrides `toString`, with a test (`SEC-1`, `SEC-2`).
- Show only the masked identifiers the server sent, and never reveal whether an account exists (`SEC-3`, `SEC-4`).
- Server words are shown only where `SEC-5` lists. Passkeys are off unless the app turns them on (`SEC-10`).
- Never turn on the SDK's HTTP logging in the library or in a snippet: it logs request bodies, codes and passwords included.
- Report a vulnerability through Auth0's [Responsible Disclosure Program](https://auth0.com/whitehat), never in an issue, a PR or these files (`SEC-11`).

Full rules: [references/rules-security.md](references/rules-security.md).

---

> The sections below are reference. Each keeps a one-line summary here and links to the detail.

## Commands

```bash
./gradlew :universal_components:assembleRelease   # build the AAR
./gradlew :universal_components:test              # unit tests: JVM, no credentials
./gradlew :universal_components:lint detekt       # Android Lint, then detekt (0 issues)
```

**The gate** (CI's steps without `clean`, plus the sample app): `./gradlew :universal_components:assembleRelease :universal_components:lint :universal_components:test detekt :app:assembleDebug`

See [references/commands.md](references/commands.md) for the full list, what the gate and CI do not check (R8, the published POM, Dokka), the sample app, quick architecture checks and the release steps. Read only when you need to run, build or release something.

## Testing

The default `:universal_components:test` suite is JVM unit tests (JUnit 4, MockK, Truth) and needs no credentials. See [references/testing.md](references/testing.md) for conventions, fakes and how retries are tested. Read when you write or change a test.

## Code Style

Kotlin official style. detekt must report 0 issues: lines up to 140 characters in main code and 200 in tests, no wildcard imports, no `TODO:` comments. Fit its limits by refactoring, never by suppressing. See [references/code-style.md](references/code-style.md) and [references/rules-ui.md](references/rules-ui.md) for naming, examples and the UI rules. Read when you write or change code.

## Git Workflow

Branches: `feature/<name>`, `fix/…` or `bugfix/…`, `docs/…`, `refactor/…`, `task/…`, and `release/<version>`. PRs are squash-merged: the commit subject is the PR title, one plain sentence. Fill every section of `.github/PULL_REQUEST_TEMPLATE.md` (Description, Type of Change, References, Testing, Screenshots, Checklist). See [references/git-workflow.md](references/git-workflow.md) for the details and the review checklist. Read when you open or review a PR.

## Common Pitfalls

Five platform gotchas and the mistakes agents repeat are in [references/pitfalls.md](references/pitfalls.md). Read when something behaves in a way the rules do not explain.

## Docs Update Rules

A PR that changes public API, configuration or behaviour an app relies on is not complete until `README.md` and `EXAMPLES.md` are updated in the same PR. See [references/docs-update.md](references/docs-update.md) for the tracked docs and the code-to-docs table. Read when you change anything an app can see.

## Architecture and Rules

`domain/` holds no UI, `data/` is the only layer that calls the SDK, and `presentation/` draws and decides. Embedded flows are a pure reducer plus a store; My Account is the older ViewModel code. Numbered rules (`API-`, `LAY-`, `CON-`, `STA-`, `ERR-`, `SEC-`, `UI-`, `PAR-`, `STY-`, `DOC-`, `TST-`) are cited in reviews and PRs. List them with `grep -rhE '^- \*\*[A-Z]+-[0-9]+\.' references/`.

- [references/architecture.md](references/architecture.md): layers, terms, where to start, parity with the iOS app. Read first when you are new to the repo.
- Rules: [public API](references/rules-public-api.md), [layering, concurrency, state and errors](references/rules-architecture.md), [security](references/rules-security.md), [UI](references/rules-ui.md). Read the one for the layer you touch.
- Feature guides: [embedded login](references/feature-embedded-login.md), [embedded sign-up](references/feature-embedded-signup.md), [MFA challenge](references/feature-mfa-challenge.md), [My Account](references/feature-my-account.md), [theme](references/feature-theme.md), [toast](references/feature-toast.md). Read the one for your area before you change it.
