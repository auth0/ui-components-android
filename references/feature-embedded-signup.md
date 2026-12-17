# Embedded sign-up guide

Read when you add or change the sign-up flow, an identifier kind, the password or passkey steps, or how sign-up errors and Back behave.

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
