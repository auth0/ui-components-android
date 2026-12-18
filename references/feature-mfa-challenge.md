# MFA challenge guide

Read when you add or change an MFA factor, an MFA screen, the MFA engine or reducer, or how MFA ends.

**Ownership.** MFA's challenge runs inside embedded login, on the first factor's session. Its set-up of a factor runs inside embedded sign-up, on the new account's session.

- `LoginFlowViewModel` starts a challenge on `EmbeddedLoginError.MfaRequired(factors)`, which a code, password or passkey check can return.
  - Each visit gets a new `MfaEngine(MfaReducer(factors), mfaRepository, hostScope = viewModelScope, onEffect = …)`.
  - It shows `LoginState.Mfa` **before** `engine.start()`, so an ending reached while starting replaces it.
- `SignupViewModel` starts a set-up on `SignupError.SetUpRequired(options)`, which `verify` (an existing account with no second factor), `createAccount` and `createAccountWithPasskey` can return. It builds `MfaEngine(MfaReducer(emptyList(), options), repository.mfaRepository(), …)` and keeps it in `mfa`, so a rotation does not lose it.
  - `UniversalComponentsModule` builds the `MfaRepositoryImpl` on the sign-up's own `EmbeddedAuthSteps`, like the login's, and hands it to the sign-up repository: the sign-up and its set-up carry on one SDK session.
  - `SignupHost` draws the engine with `MfaHost`, cross-faded from the sign-up's screens (a headless configuration is drawn as the standard screens, `forSignup()`). The Back arrow follows `MfaState.isBackAvailable`.
  - Its ending: `Authenticated` stops the engine and the sign-up goes on to its success screen (`AccountCreated` for a new account, `SignedIn` for one that existed); `Restart` (Back from the list, or a replaced screen's Cancel) is `leaveSetUp`, an `Exit`; `Failed` leaves the error screen on show until the user leaves.
- The factors come from `toMfaFactors()` (`MfaFactorMapper`), which the login repository calls when the first factor ends in `MfaRequired`.
- `MfaHost` draws it. A headless app draws it from an `MfaStepStream` (see Customising).
- Step-up is not supported, and the sign-in never sets a factor up: only sign-up tells the server it can run a set-up (its `CAPABILITIES`). Process death starts the sign-in again.
- Setting a phone up runs on the same engine and reducer (`EnrollmentReducer`, see Setting up a phone). A flow turns it on by giving `MfaReducer` the options to offer. `MfaHost` draws it as the list of what can be set up (`AuthenticatorListHeader.Enroll`) with one sheet over it that changes from the number to the code and then the recovery code; sign-up is the one flow that offers it.

**The loop** (`MfaContract.kt`):

| Type | Its one job |
|---|---|
| `MfaRound` | One round's factors and its list rules: `canSwitch` (more than one factor) and `showsList` |
| `MfaState` | What to draw: `ChooseFactor`, `SendingChallenge`, `PushWaiting`, `CodeEntry`, `SaveRecoveryCode`, `Failed`, and for a set-up `ChooseEnrollment`, `EnrollNumber`, `RecoveryCodeMissing` |
| `PushPhase` / `CodePhase` | What is on its way on a push or code screen: `Waiting`, `Checking`, `Resending` / `Ready`, `Verifying`, `Resending`. Back, "Verify another way" and late answers are decided by phase |
| `MfaIntent` | What the user did: `SelectFactor`, `ChooseAnotherFactor`, `Back`, `Cancel`, `SubmitCode`, `ConfirmRecoveryCode`, `Resend`, and for a set-up `SelectEnrollment`, `SubmitNumber`, `Edit`, `CloseSheet`, `RetryRecoveryCode` |
| `MfaOutcome` | What the server answered: `PushSent`, `PushPending`, `SignedIn`, `PushRejected`, `AnotherFactor`, `CodeSent`, `CodeRejected`, `CodeFailed`, `RecoveryCodeRotated`, `SendFailed`, `CheckFailed`, and for a set-up `EnrollSent`, `EnrollRefused`, `RecoveryCodeRequired`, `RecoveryCodeFetched`, `RecoveryCodeFetchFailed`. Only `MfaEngine` creates these |
| `MfaCommand` | Work for the engine: `SendPush`, `SendPhoneCode`, `SendEmailCode`, `VerifyCode`, `ConfirmRecoveryCode`, `SchedulePushCheck`, `CheckPush`, `CancelChallengeWork`, `CountDownResend`, `EnrollPhone`, `StartRecoveryCode` |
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

- The wait between checks is the server's `pollInMs`, kept between 1 and 60 s (`CHECK_MS_RANGE`, `CON-7`).
  - The reducer falls back to 2 s if it gets none (`DEFAULT_CHECK_MS`). In practice the SDK drops a push offer that has none.
  - A later check with no value keeps the last wait.
  - A "slow down" answer waits the longer of the server's value and the last wait plus 2 s (`SLOW_DOWN_STEP_MS`).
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

**Setting up a phone** (`EnrollmentReducer`, which `MfaReducer` hands the set-up intents and outcomes to):

- The list of what can be set up always comes first, even with one option. `MfaFactorId.PhoneEnrollment` names the set-up on the public side.
- The reducer checks the number before anything is sent: spaces of any kind, dashes of any kind, dots, brackets and hidden direction marks are dropped, and what is left must be a `+` and 7 to 15 digits, the first not 0. The SDK sends the number as it is, so a number that can't work is never sent.
- The code step is `CodeEntry` on an `EnrolledPhone`. Resend is always on offer, and an expired code (`enrollment_expired`, read as `TokenExpired`) opens it at once.
- Back goes one step (the code to the number, the number to the list). Closing the sheet goes straight to the list. Both do nothing while a request is on its way, a code that goes out again included (`MfaState.isSheetOpen`): leaving then, and setting up again, could send a second text.
- A number the server refuses, or a limit on texts, keeps the set-up open on the number (on the code, for a resend). A resend whose number is now refused ends it.
- On screen (`MfaEnrollmentScreens.kt`), the list, the number and the code are one step for the transition (`MfaHost.transitionIdentity` and `navigationDepth`), so nothing slides between them.
  - The number field takes the digits of any script and sends them as 0-9. A leading 0 is the trunk prefix and is dropped, except for the dial codes 39, 378, 225, 229 and 241 (`dialledFrom`); a number that starts `00` is refused on the device.
  - The country list (`MfaCountryStep.kt`) is a step of the same sheet. The sheet is locked over it, so its own Back handler returns to the number. A search matches a dial code with or without the `+`, and a name with or without its spaces. A row shows the name with its words apart (`displayName`), while the state keeps the identifier (`Country.name`).
- A first send with no answer keeps the number, so the user may tap again; the send may have reached the server. Any other failure ends the set-up. `MfaError.TooManyAuthenticators` is the one for a user who is at the server's limit of second factors.
- **The recovery code.** When the right code is answered with a request for a recovery code (`CodeStatus.RecoveryCodeNext`, then `MfaOutcome.RecoveryCodeRequired`), the code step keeps spinning on `Verifying` while `MfaCommand.StartRecoveryCode` runs: no screen comes between, and Back and close do nothing.
  - The code then shows on `SaveRecoveryCode(isSetUp = true)`, in the same sheet (`MfaFactorId.RecoveryCodeEnrollment`, a `RecoveryCodeChallengeModel` with `newCode` set). The sheet can't be left: no close button, `isDismissLocked`, and `isSecure` keeps it out of screenshots and recents. Continue sends `ConfirmRecoveryCode`, and the engine ends in `Authenticated`.
  - A lost connection, or a server that could not answer (`MfaError.Unexpected`, a 5xx say), before the code came keeps the sheet on `RecoveryCodeMissing` (`cause` is `NoConnection` or `ServerFailed`): no code, the line for that cause (`noConnection`, or `requestFailed`) and **Try again** (`RetryRecoveryCode`, which sends `StartRecoveryCode` again; `isRetrying` while it is on its way). The typed code is never sent a second time. Any other failure, on the first ask or a retry, ends the set-up.
  - The same two failures on Continue keep the code on `SaveRecoveryCode` with `requestError` set, to tap again, in a set-up only: the account and the phone exist, so ending would leave the user with no credentials, and the SDK keeps its session through a 5xx and a lost connection (`updateSessionFromFailure`). A sign-in's own recovery code still ends on anything but a lost connection. A session that has ended is found out by the next tap, which ends the set-up.
  - Whether a retry after a reply that was lost but processed is answered as a code, a sign-in or a refusal is the server's: a refusal ends the set-up; a sign-in is not a code, is read as `Unexpected` and offers Try again once more, which finds the session gone. Check it on a tenant before relying on it.
  - A set-up left half-way (Back from the list, the app closed, an ending) is not picked up by the sign-in, whose steps never set a factor up.
- `MfaState.isBackAvailable` says whether Back does something: the list leaves, an idle sheet steps back, the error screen is left; not while a request is on its way, nor on the recovery code. The sign-up's Back arrow follows it, so TalkBack does not announce an enabled button that does nothing.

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

**One request at a time** (`CON-2`). Every send, verify and confirm goes through the engine's one `request` lane. The push check runs on its own, and the lane waits for it:

- a call waits for a push check in flight to be answered first;
- a new call replaces the one before it: if that one was still waiting, it never goes out; if it was already out, only its answer is dropped;
- a call still waiting when its screen is left (the list, a new round, the end of MFA) is cancelled and never goes out. This matters most for a recovery code, which must not be used up for a screen nobody sees.

The MFA repository has no lock of its own: each of its functions is one SDK step, and the `request` lane orders them.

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
- `MfaScreens { pushChallenge { … }; phoneChallenge { … }; emailChallenge { … }; totpChallenge { … }; recoveryCodeChallenge { … }; authenticatorList { … }; phoneEnrollment { … }; error { … } }` replaces a screen.
  - A replacement gets the same model and the resolved words.
  - `phoneEnrollment { … }` replaces the number of a set-up and `phoneEnrollmentCode { … }` its code. The code is a phone model under `MfaFactorId.PhoneEnrollment`, so it never goes to the app's own phone challenge screen. The words are `MfaMessages.phoneEnrollment`, and `errors.tooManyAuthenticators` for the limit.
  - `recoveryCodeEnrollment { … }` replaces the recovery code that follows (`MfaFactorId.RecoveryCodeEnrollment`, a `RecoveryCodeChallengeModel` with `newCode` set; null with `requestError` and `retry` when the code did not come). Its words are the sign-in's `recoveryCodeChallenge` ones, `tryAgain` included. A replaced screen draws the whole step, with no list behind.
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
3. the login's `CAPABILITIES` in `EmbeddedLoginRepositoryImpl`, if the factor needs a new SDK capability: the server offers only what the app says it can drive. Sign-up has its own set in `EmbeddedSignupRepositoryImpl`; a new MFA factor doesn't touch it;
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
