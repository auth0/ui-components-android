# Docs update rules (DOC)

Read when a change touches public API, configuration, behaviour an app relies on, or any rule, command or flow described in AGENTS.md or references/.

## Tracked docs

| Doc | What it covers | Exists |
|---|---|---|
| `README.md` | Requirements, installation, setup for authentication, initializing the library, using My Account components, running the sample app, troubleshooting | present |
| `EXAMPLES.md` | Initialization, theme customization, Embedded Login (sign-up, MFA, passkeys and "Flow Behaviour"), toast | present |
| `app/` sample app | A runnable app that uses the library against a tenant | present |

CHANGELOG.md is not tracked here: its entry is written in the release PR (`DOC-2`).

## When you change code, update these docs

| When this changes | Update these docs |
|---|---|
| Public API: entry-point composables, `MfaConfiguration`, `EmbeddedEntryConfiguration`, theme and toast types, callbacks | `README.md` (usage), `EXAMPLES.md` (every affected sample), the `app/` screens that use it |
| Configuration: `Auth0UniversalComponents.initialize`, `PasskeyConfiguration`, theme configuration | `README.md` (configure and initialize), `EXAMPLES.md` |
| Flow behaviour: screen order, Back, where an error shows, where Try again leads | `EXAMPLES.md` ("Flow Behaviour") |
| A string resource name apps override | `EXAMPLES.md` where it tells apps to declare it (`API-7`) |
| Requirements or the Auth0.Android version a feature needs | `README.md` ("Requirements") and every "requires Auth0.Android" line (`DOC-1`) |
| A new public composable or method | `EXAMPLES.md` (add a usage sample) |
| A public composable or method removed or renamed | `README.md` and `EXAMPLES.md` (fix every reference) |

When you touch code that maps to a doc above, update that doc in the same PR.

## Rules

- **DOC-1. A feature PR updates `EXAMPLES.md`** when it changes public API or behaviour an app relies on, including "Flow Behaviour", the passkey setup notes and version requirements. Raising `auth0` in `libs.versions.toml` updates every "requires Auth0.Android" line in EXAMPLES.md and README in the same PR.
- **DOC-2. `CHANGELOG.md`, `.version` and the README's version line change only in the release PR** ([commands.md](commands.md)).
- **DOC-3. README and EXAMPLES snippets must compile against the current API.**

## Keeping AGENTS.md and references/ true

Update `AGENTS.md`, or the file in `references/` that holds it, **in the same PR** when the PR:

- adds or changes a rule, or makes an exception to one;
- adds, renames or changes public API, a public default, or a callback contract;
- changes a command (build, test or release).

Reviewers check this ([git-workflow.md](git-workflow.md)). Keep entries short, and name files and types so they can be checked. Give a command instead of a count or a date, and link to the file that holds a version or a number instead of copying it.

- **Rule IDs are stable.** Never renumber or reuse one. To retire a rule, leave its line as `- **XXX-n. Retired.** See YYY-m.`
- Keep the hard rules and the gate inside the first few thousand characters: some tools read only the start of a long file.
