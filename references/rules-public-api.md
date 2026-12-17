# Rules: public API and compatibility (API)

Read when you add or change a public declaration, a string resource apps override, a default, a callback, the library manifest or the R8 rules shipped to apps.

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
