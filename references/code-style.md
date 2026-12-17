# Code style, scope and naming (STY)

Read when you write or change code and want the repo's style, scope and naming rules.

- **STY-1. Lean code.** Reuse what exists (states, types, screens, helpers) before adding. No speculative abstractions. Keep a PR to its feature: an unrelated layout fix or refactor gets its own PR.
- **STY-2. Don't refactor, rename or "tidy" code outside the task,** and don't fix a known gap in passing. Each is its own PR, and `PAR-3` applies to anything a user sees.
- **STY-3. No new dependency, Gradle plugin, CI step or tool** (for example API dump or validators, Robolectric, Turbine, a DI framework, a detekt or lint baseline) unless a maintainer asks. Suggest it in one line instead.
- **STY-4. detekt reports nothing (`maxIssues: 0`), and you fit its rules by refactoring.**
  - Never add `@Suppress`, `@SuppressLint`, `tools:ignore`, a baseline, or a raised threshold in `config/detekt/detekt.yml` to get past a check. The one exception: a new ViewModel factory's `create` carries `@Suppress("UNCHECKED_CAST")`, as the existing factories do. There is no baseline file (detekt or lint); don't add one.
  - Make room with small, behaviour-neutral moves (a top-level private function, inlining a one-use helper), and say in the PR which existing code moved. Several limits fail **at** the number ([commands.md](commands.md)).
  - detekt scans `src/test` as well as `src/main`.
  - The existing suppressions are narrow; don't add another (`grep -rn "@Suppress" universal_components/src/main --include='*.kt'`). Some older ones (`LongParameterList` in `ResolvedMfaMessages`, `UnusedParameter` on `MfaLoadingScreen`) predate this rule and stay as they are.
- **STY-5. Code style is enforced by detekt and its formatting rules** (`config/detekt/detekt.yml`): indentation, import order, no wildcard imports, line length (140 in main code, 200 in tests) and the `TODO:` ban. No tool checks trailing commas or named arguments, so review does: new multi-line parameter and argument lists use trailing commas, and a call that passes several values uses named arguments. Composables use PascalCase.
- **STY-6. Comments explain why, briefly:** one short KDoc line per new internal type (public ones follow `API-9`), an inline comment only where the reason isn't obvious, and no comment restating the code. A KDoc that is no longer true is a bug: fix it in the PR that makes it untrue.
- **STY-7. Naming.** Repositories are `XRepository` and `XRepositoryImpl`; ViewModels `XViewModel` with `XViewModelFactory`; My Account use cases `VerbNounUseCase`; screens `XScreen`; a pure rules file for one sign-up step `XStep.kt` (`SignupPasswordStep.kt`; `MfaStep.kt` holds public models); tests `XTest`. Use the words the code already uses (`Reducer`, `Engine`, `Host`, `Renderer`, `Store`); don't coin new ones.
- **STY-8. Words for MFA** (in new code and KDoc, strings, public KDoc, EXAMPLES.md and PR text): the login hands MFA an **additional step** (the server's continuation, `EmbeddedLoginError.MfaRequired`); the user picks from **eligible factors** (`NoEligibleFactors` when there are none); a **factor** is one way to prove who you are. Don't call MFA the "second" step or factor. Older internal KDoc does; leave it unless you are rewriting that line anyway (`STY-2`).

## Naming conventions

- Kotlin official style, enforced by detekt and its formatting rules (`config/detekt/detekt.yml`); composables are PascalCase.
- Types follow `STY-7`: `XRepository` / `XRepositoryImpl`, `XViewModel` with `XViewModelFactory`, `XScreen`, `XTest`, and `VerbNounUseCase` for My Account.
- Use the words the code already uses (`Reducer`, `Engine`, `Host`, `Renderer`, `Store`); don't coin new ones.

## Good and bad

Colours, sizes and spacing come from the theme (`UI-1`). From `EntryStepLayout.kt`:

**✅ Good:**

```kotlin
Spacer(Modifier.height(Auth0Theme.dimensions.spacingLg))
```

**❌ Bad:**

```kotlin
Spacer(Modifier.height(24.dp))
```

A suspending call around a system sheet rethrows cancellation, so what waits for the sheet is never left waiting (`CON-3`). From `SheetAnswer.kt`:

**✅ Good:**

```kotlin
val ended = try {
    activity?.let { show(it) } ?: withoutActivity
} catch (cancelled: CancellationException) {
    answer(whenCancelled(cancelled))
    throw cancelled
}
answer(ended)
```

**❌ Bad:**

```kotlin
val ended = try {
    activity?.let { show(it) } ?: withoutActivity
} catch (e: Exception) {
    failed   // swallows the CancellationException
}
```

## Patterns used in this project

- Sign-up and MFA are a pure reducer plus a store that runs its commands; the login is a ViewModel state machine ([architecture.md](architecture.md)).
- Dependency injection is manual: factories in `di/UniversalComponentsModule` (`STY-3`).
- A screen's state is one sealed type, and failures are typed values: `Result<T, LoginFailure | SignupFailure | MfaError>` ([rules-architecture.md](rules-architecture.md)).
