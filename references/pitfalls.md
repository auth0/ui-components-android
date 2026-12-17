# Common pitfalls

Read when a build, a test or a change behaves in a way the rules do not explain.

## Platform gotchas

- **detekt limits fail at the number.** `TooManyFunctions` set to 30 means at most 29, and `@Composable` functions are not exempt from `LongParameterList`. Refactor to fit; never suppress (`STY-4`, [commands.md](commands.md)).
- **R8 never runs here.** No module minifies, so a type that the SDK reads with Gson, that is a navigation argument, or that is loaded by name needs a rule in `consumer-rules.pro` (not `proguard-rules.pro`, which is not shipped). Check it with a minified build of an app.
- **`getString(id, args)` always formats.** A `%` in an app's replacement word throws, so words an app can replace are read with `getString(id)` when they take no arguments (`UI-5`).
- **`Auth0UniversalComponents` throws before `initialize`.** In a preview or test, pass fakes, or `ResolvedMfaMessages.from(context)` for words; never call `initialize` in a test (`TST-4`).
- **`SecureWindow` secures the Activity's window only.** A Dialog or bottom sheet that hosts a screen has its own window, which the app must secure (`SEC-6`).

## Mistakes agents repeat

- Fixing a detekt finding with `@Suppress`, a baseline or a raised threshold, instead of refactoring (`STY-4`).
- Testing a retry only against a client that never loses its session: it passes while the real SDK fails (`TST-6`).
- Adding a login method or a sign-up kind and missing a helper that silently falls back to email: [feature-embedded-login.md](feature-embedded-login.md) and [feature-embedded-signup.md](feature-embedded-signup.md) list them.
