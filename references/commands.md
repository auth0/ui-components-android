# Commands, CI and release

Read when you need to build, test, lint, run the sample app, check what CI does, or cut a release.

## Core commands

Copy-paste ready, from the repository root. These are the commands CI runs (`.github/workflows/test.yml` and `detekt.yml`), plus the sample app. Use the JDK that matches the Java target in the module `build.gradle` files.

```bash
# Build the AAR
./gradlew :universal_components:assembleRelease

# Run all unit tests (JVM, no credentials). CI runs: ./gradlew clean :universal_components:test
./gradlew :universal_components:test

# Lint: Android Lint (abortOnError = true), then detekt (style and formatting, 0 issues)
./gradlew :universal_components:lint
./gradlew detekt

# Auto-fix what detekt's formatting rules can fix
./gradlew detekt --auto-correct

# Build the sample app against the library
./gradlew :app:assembleDebug

# Clean
./gradlew clean
```

**The gate** is CI's steps without `clean`, plus the sample app. Before a change is called done, this passes:

```bash
./gradlew :universal_components:assembleRelease :universal_components:lint :universal_components:test detekt :app:assembleDebug
```

To run one test class:

```bash
./gradlew :universal_components:testDebugUnitTest --tests "com.auth0.universalcomponents.feature.embedded.presentation.LoginFlowViewModelTest"
```

**What the gate and CI don't check:**

- **R8.** No module minifies, so no build here runs R8. Rules for apps go in `consumer-rules.pro` or the repo-root `proguard/`, never in `proguard-rules.pro` (not shipped). A new type that the SDK reads with Gson, that is a navigation argument, or that is loaded by name needs a rule: check it with a minified build of an app.
- **The published POM.** It lists only `implementation` dependencies, and silently drops any whose version can't be resolved. After a dependency change, read the generated POM (`generatePomFileForReleasePublication`).
- **Dokka.** CI doesn't run it, so a KDoc Dokka can't process first fails when a release is published. After you change public KDoc, run `./gradlew :universal_components:dokkaHtml`.
- **The sample app.** CI never builds `:app`. `:app:assembleDebug` proves the library builds only while `app/build.gradle` depends on `project(":universal_components")`.
- **Architecture.** No test checks imports: use the quick checks in [Quick checks](#quick-checks).
- **A device.** For UI and flow changes, a green build is not enough: run the change through the sample app on a device before the PR is marked ready, on the minSdk API level and the newest API you have, named in the PR's Test Configuration. An agent without a device says so in the PR.

**The sample app** needs Node (the floor is the `engines` of its dependencies in `app/scripts/package-lock.json`) and the Auth0 CLI logged in (`auth0 login`) and pointed at the tenant (`auth0 tenants use <tenant-domain>`). Run `npm install` in `app/scripts`, then `npm run auth0:bootstrap <tenant-domain>`. It writes real values into `app/src/main/res/values/strings.xml`; never commit them (`SEC-9`).

**detekt** (`config/detekt/detekt.yml`) builds on detekt's default rules, scans `universal_components` main and test sources only (not `app/` or the Gradle scripts), and has no baseline.

- `TooManyFunctions`, `CyclomaticComplexMethod`, `LargeClass`, `LongMethod` and `LongParameterList` fail **at** their number, so a limit of 30 means at most 29. `ReturnCount` and `MaxLineLength` fail one above theirs.
- `@Composable` functions are not exempt from `LongParameterList`.
- Rules that need type resolution (`VarCouldBeVal`, `UnsafeCast`, `InjectDispatcher`) don't run, because the plain `detekt` task has no classpath. Write code that would pass them anyway: no hard-coded `Dispatchers.IO`, `Default` or `Unconfined` in new code.

**CI.**

- `detekt.yml` runs on pushes to branches of this repo and the merge queue, not on `pull_request`: run `detekt` yourself for a PR from a fork.
- Dependabot updates GitHub Actions only. Kotlin, AGP, Compose, Auth0.Android and every other dependency are bumped by hand, in a PR whose task is the bump (`DOC-1`, `API-2`).
- `CODEOWNERS` gives every path to `@auth0/project-dx-sdks-engineer-codeowner`.

**Release.** Releases have their own PR. Feature PRs never change `.version` or `CHANGELOG.md` (`DOC-2`).

1. Branch `release/<version>` from `main`. The name must be `release/` plus the exact text of `.version`: the workflow reads the release notes from that branch's PR, and fails without one. The release tool (`.shiprc`) bumps `.version` and the version in `README.md`. Add the `CHANGELOG.md` entry in the existing format, and update a changed dependency's version in `NOTICE.md`.
2. Open a PR titled `Release <version>`. Its body is the release notes (the CHANGELOG entry): the workflow publishes it as the GitHub release text.
3. On merge, `release.yml` runs the RL scan on the release AAR, stops if the tag already exists, uploads to the Maven Central staging repository and closes it, and creates the GitHub release (marked pre-release when the version contains `beta` or `alpha`). The publish job runs in the GitHub environment `release`, which needs a reviewer's approval before it starts. The workflow does not release the closed staging repository: a maintainer publishes it by hand in the Central Portal, and only then is the version on Maven Central. The tag and the release name are the bare version, with no `v`.
4. A manual run has no branch check: start it from `main`. It still needs the release PR for that version.

A publish run without `-PisSnapshot=false` publishes `<version>-SNAPSHOT` (`gradle/versioning.gradle`). Only the Maven coordinates change: `BuildConfig.VERSION_NAME` (and so the telemetry user agent) and the AAR's `versionName` stay `<version>`.

## Quick checks

Each gives the stated result on `main` today. A PR that changes the result says why.

```bash
M=universal_components/src/main/java/com/auth0/universalcomponents
K="--include=*.kt"
grep -rln $K "EmbeddedAuthClient(" $M        # only di/UniversalComponentsModule.kt   (LAY-3, CON-1)
grep -rln $K "MyAccountAPIClient(" $M        # only data/MyAccountProvider.kt         (LAY-7)
grep -rnE $K 'println\(|printStackTrace|android\.util\.Log' $M | grep -v utils/logging/Logger.kt     # nothing (SEC-1)
grep -rln $K "import com.auth0.universalcomponents.feature.embedded" $M/feature/mfachallenge \
  | grep -v /presentation/screens/        # nothing                                (LAY-4)
grep -rnE $K 'import com\.auth0\.universalcomponents\.feature\.embedded\.(presentation\.(LoginFlowViewModel|LoginState|LoginRenderingHost)|data\.repository|domain\.)' \
  $M/feature/embedded/signup              # nothing                                (LAY-5)
grep -rlE $K 'import (androidx\.compose|android\.content|androidx\.annotation\.StringRes|com\.auth0\.universalcomponents\.R$)' \
  $M/domain $M/feature/embedded/domain $M/feature/embedded/signup/domain $M/feature/mfachallenge/domain   # nothing (LAY-1)
find $M -name '*ViewModel.kt' -o -name '*Reducer.kt' -o -name 'MfaEngine.kt' | xargs grep -lE 'import android\.(content|app)\.'   # nothing (LAY-6)
grep -rln $K "import androidx.credentials" $M | grep -v -e utils/CredentialManagerUtil.kt -e Auth0UniversalComponents.kt \
  -e ui/passkeys/PasskeyViewModel.kt      # nothing                                (LAY-8, CON-8)
grep -rlE $K 'CredentialsManager|SharedPreferences|DataStore|KeyStore' $M/feature $M/data/embeddedauth   # nothing (SEC-8)
grep -rnE $K '[0-9]\.(dp|sp)\b|\bColor\(0x' $M/feature $M/presentation/ui/flow   # only literals that already exist; add none (UI-1)
grep -rhoE $K 'R\.string\.[a-z0-9_]+' $M/feature $M/presentation/ui/flow | sort -u \
  | grep -vE '^R\.string\.(embedded_login_|embedded_entry_|embedded_signup_|auth0_mfa_|auth0_toast_)'   # only the unprefixed strings named in UI-5
grep -rniE '\bios\b' $M universal_components/src/test universal_components/src/main/res   # nothing (PAR-5)
grep -rn $K "@Suppress" $M                # only the existing narrow ones           (STY-4)
grep -rn "Thread.sleep" universal_components/src/test     # nothing                (TST-7)
git diff --cached --name-only | grep -E 'strings.xml|app/build.gradle|libs.versions.toml|local.properties'   # nothing (SEC-9)
```
