# Embedded login (first factor) guide

Part of the root `AGENTS.md`: its hard rules and the rules for the layers you touch apply here too. This guide covers the login's first factor only.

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
| MFA, running | MFA's own Back (the MFA guide, `../mfachallenge/AGENTS.md`) |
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
