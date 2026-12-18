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
    mfa: MfaConfiguration = MfaConfiguration(),
    onAccountCreated: () -> Unit = {},
)
```

- `mfa` customises the set-up of a second factor that can follow the account (see Set-up of a second factor). It sits before `onAccountCreated`, which stays last (`API-5`); adding it was an `API-2` change, as a caller that passes `onAccountCreated` by position no longer compiles.
- The same flow opens from the login's "Sign up" link (`LoginWithSignup`), which passes the login's own `mfa` on.
- With one kind of identifier, its own entry screen is drawn. With more than one, one form. An entry screen also comes back, in either case, when the server asks for a kind after a code.
- The "Log in" link shows only when sign-up was opened from the login, and only on an entry screen, never on the form of several identifiers. In the login, that link, and Back from a screen where Back leaves, both return to the login.

**Session.** A sign-up has its own `EmbeddedAuthClient`, built lazily the first time its ViewModel is created (`LAY-5`). `UniversalComponentsModule.provideSignupViewModelFactory` builds its repository and the MFA repository for the set-up on the same `EmbeddedAuthSteps`, so the account and its set-up share the one session.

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
| `SignupViewModel` | The store: sets the state, clears `typedPassword` unless `keepsPassword`, runs the commands in order, sends the effect. One decision of its own: a `SignupError.SetUpRequired` goes to MFA before the reducer sees it (see Set-up of a second factor) |
| `SignupHost` | Draws, handles effects (toasts, the passkey sheet, the app's callbacks), the one `BackHandler`, `LeaveWhenDisposed`; draws the set-up with `MfaHost` in place of the screens |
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
- **Existing account.** If the server signs the user in at verify, that is a normal `onAuthenticated`. `onAccountCreated` is not called. An existing account that has no second factor, and whose code is answered with nothing but a set-up to run, is handed to the set-up the same way, and is signed in, not created.
- **Set-up of a second factor.** When the tenant asks the account for a second factor before it signs in, the repository answers `SignupError.SetUpRequired(options)`.
  - It is its own case of `SignupError`, none of Fixable, Transient or Fatal: it is no ending, the SDK's session stays open, and nothing marks it ended. The repository notes it and hands it on; the view model takes it before the reducer sees it (`handsOffToSetUp`).
  - The view model builds an `MfaEngine` on `repository.mfaRepository()` (see `feature-mfa-challenge.md`) and the host draws it in place of the sign-up screens, cross-faded. The password is dropped as the account is made.
  - Its ending is the sign-up's: signed in is `AccountCreated` (`SignedIn` for an existing account); Back from the list, and "Start over" on its error screen, are `Exit`, because the account exists and there is no form to go back to.
  - The Back arrow follows what the engine's Back would do: dimmed while a request is on its way and on the recovery code.
  - Only sign-up tells the server it can run a set-up (`ENROLL_PHONE`, `ENROLL_RECOVERY_CODE`, `CONFIRM_RECOVERY_CODE` in its `CAPABILITIES`); the login's list is unchanged.
  - A set-up left half-way is not picked up again by the sign-in, whose steps never set a factor up.
- **"Sign-up isn't available"** (`Unavailable`). Shown when:
  - the server offers no sign-up;
  - a required kind has no screen (for example a username);
  - nothing is required;
  - a passkey is required and the app turned passkeys off, or the account step offers no passkey this flow can create (no ES256 key).
- **"Start over" endings, not `Unavailable`:**
  - a menu that asks for nothing this flow can give, after opening or after a code (`SignupNext.NothingToDo`);
  - a required passkey refused for the last time, or one the device can't create;
  - **more steps required**: the tenant asks for something after the account that these screens can't run (a factor other than a text-message phone, say). A phone to set up is run as the set-up above.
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

- `SignupError` is Fixable (inline under its field, choice or button), Transient (full screen, "Try again") or Fatal (full screen, "Start over"). `SetUpRequired` is none of them: it is not an ending (see Set-up of a second factor).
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
