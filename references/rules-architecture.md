# Rules: layering, concurrency, state and errors (LAY, CON, STA, ERR)

Read when you add or change a ViewModel, reducer, repository, SDK call, coroutine, retry, event or error.

## Layering (LAY)

- **LAY-1. `domain/` holds no UI:** no Compose, `R`, `@StringRes`, `Context` or presentation types. Errors name the problem; the presentation layer picks the words (`EmbeddedLoginError.text()`, `SignupError.text()`, `MfaMessagesResolver`).
- **LAY-2. In the embedded flows, only `data/` reads the SDK's answers** (`NextAction`, its exceptions, `error_description`); SDK value types may reach presentation (see Layers in [architecture.md](architecture.md)). The readers are `data/embeddedauth/` (`EmbeddedAuthSteps`, `StepAnswer`, `ServerDescription.kt`); for the login `EmbeddedLoginRepositoryImpl`, `EmbeddedLoginErrorMapper` and `NextActionMapper`; for sign-up `SignupMenu.kt` (the only file that looks inside a sign-up `NextAction`), `SignupErrorMapper.kt` (the only sign-up file that interprets `error_description`) and `EmbeddedSignupRepositoryImpl`; for MFA `MfaRepositoryImpl`, `MfaFactorMapper` and `MfaErrorMapper`.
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

The commands in [commands.md](commands.md#quick-checks) check `LAY-1`, `LAY-3`, `LAY-4`, `LAY-5`, `LAY-7`, the no-`Context` part of `LAY-6` and the Credential Manager part of `LAY-8`. Review checks the rest.

## Concurrency and cancellation (CON)

- **CON-1. Every embedded SDK call goes through `EmbeddedAuthSteps.run`.** It holds a `Mutex`, runs the step in `withContext(NonCancellable)`, then calls `ensureActive()`. There is one instance per sign-in session: the login and MFA share one, and a sign-up has its own. Don't call `EmbeddedAuthClient` outside it, and don't make a second instance for a session that already has one.
- **CON-2. One request at a time is enforced in one place per layer.**
  - SDK: `EmbeddedAuthSteps`, because the client keeps the session inside itself and every answer changes it.
  - Login and sign-up repositories: a `Mutex` named `oneAtATime`, held from the first SDK step of a public call to its last. A public repository function never calls another (the lock isn't reentrant).
  - MFA: the engine's `request` lane orders every call; the repository has no lock ([feature-mfa-challenge.md](feature-mfa-challenge.md)).
  - ViewModel or reducer: a second tap while a request is in flight is dropped, not queued.
- **CON-3. `CancellationException` is not swallowed.** A catch rethrows it first, or rethrows it from its handler. `runCatching { … }` catches cancellation too, so its `getOrElse` must rethrow it.
  - A narrow `catch (e: SomeException)` for one specific type, at the call that throws it, is fine. A catch of `Exception` or `Throwable`, or a `runCatching`, is a catch boundary: don't add one (detekt's `TooGenericExceptionCaught` fails the first two).
  - The boundaries today turn a failure into a value: `EmbeddedAuthSteps.answerOf` (catches `Exception`) and `withErrorMapping` (My Account; catches `Throwable`), which carry `@Suppress("TooGenericExceptionCaught")`; `safeCall` (catches `Auth0Error`); `getPasskey` and `createPasskey` in `CredentialManagerUtil` (any `Exception` except cancellation becomes a `PasskeySignIn` or `PasskeyCreation`; an `Error` is rethrown); `answerSheet` (answers on cancellation, then rethrows).
  - The narrow catches today: `PasskeyViewModel` (`Auth0Error` and `CreateCredentialException`), `QREnrollmentScreen` (`WriterException`) and `DateUtil` (`DateTimeParseException`).
  - Embedded repositories return failures as values and throw nothing but cancellation. Embedded ViewModels, reducers and the MFA engine catch nothing.
- **CON-4. A started embedded SDK call always finishes; leaving only stops its answer from being heard.** Answers that arrive for a screen the user has left are dropped (MFA's few exceptions are in [feature-mfa-challenge.md](feature-mfa-challenge.md)). After `MfaEngine.stop()`, everything is dropped.
- **CON-5. The main-thread types in [Threading, lifecycle and process death](architecture.md#threading-lifecycle-and-process-death) are called only on the main thread.**
- **CON-6. A wait the user sees is measured on a `TimeSource`, never by counting ticks.** `ElapsedRealtimeSource` (`SystemClock.elapsedRealtime`) keeps counting while the device sleeps. The login stores a deadline (`CodeCooldown`); MFA and sign-up store seconds and subtract the measured time at each tick. Either way a frozen app catches up. Tests use virtual time (`TST-7`).
- **CON-7. Server-sent timing is clamped:** MFA's push poll to between 1 and 60 s (`CHECK_MS_RANGE`); resend waits are always the client's own 60 s. The rest is in [feature-mfa-challenge.md](feature-mfa-challenge.md).
- **CON-8. In embedded login and sign-up, start the passkey system sheet through `answerSheet`, in a coroutine launched with `CoroutineStart.UNDISPATCHED`, so it always answers, even when the screen leaves first.** The ViewModel never holds an `Activity`; the host passes the current one. The sheet must not hold the event collector, so launch it and don't await it (`SignupHost.kt` does this). My Account's passkey enrollment (`createCredential`) is outside this rule.

## State, events and errors (STA, ERR)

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
