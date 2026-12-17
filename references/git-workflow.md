# Git workflow, pull requests and review

Read when you branch, commit, open or review a pull request.

A **maintainer** is a member of `@auth0/project-dx-sdks-engineer-codeowner`, the team that `.github/CODEOWNERS` gives every file to.

## Branches, commits and pull requests

### Branch naming

- Branches are `feature/<name>`, `fix/…` or `bugfix/…`, `docs/…`, `refactor/…`, and `task/…` for chores and tooling; releases are `release/<version>`.

### Commit messages and the PR title

- PRs are squash-merged. The commit subject is the PR title (with a single commit, that commit's subject), and the body is every commit message in the PR, so keep each one clean (`PAR-5`). Write the title as one plain sentence, for example "Create a passkey at the end of sign-up". A stacked PR says "Stacked on #N".

### Pull request description

- Use `.github/PULL_REQUEST_TEMPLATE.md` and fill every section, with its headings as they are. Tick "Breaking change" for anything `API-2` lists, and add screenshots for a UI change. Inside Description, say what it adds in user terms, the failure paths and where each error shows, the public API added or changed, the docs changed (EXAMPLES.md), the visual changes for every app as a "For the release notes" line, any deliberate behaviour difference (`PAR-3`), and where a reviewer's attention is most useful ("Please look at"). A release PR's body is its release notes instead.

## Review checklist

Authors run it before asking for review; reviewers use it while reviewing. Cite the rule ID in each comment, and mark it **must fix** (a rule or a defect), **should fix**, or **nit**. Don't ask for a fix to a known gap the PR doesn't touch (`STY-2`), or for a user-facing change that iOS lacks (`PAR-3`): ask for it on both platforms instead.

- [ ] **Why does it exist?** Every new type, flag, lambda and state has a purpose and duplicates nothing (`STA-4`, `STY-1`).
- [ ] **The rules for what it touches** ([rules-public-api.md](rules-public-api.md), [rules-architecture.md](rules-architecture.md), [rules-security.md](rules-security.md), [rules-ui.md](rules-ui.md)): walk the rule IDs of each layer the PR changes, and check the tables in the `feature-*.md` file for the area (where an error shows, where Try again leads, Back) for the area.
- [ ] **Parity and words.** Same behaviour as iOS, Android-idiomatic inside; "iOS" named only where `PAR-5` allows; "additional step" and "eligible factors", never "second factor" (`PAR-1`…`PAR-5`, `STY-8`).
- [ ] **Tests and docs.** A test for every new branch, ordering case and session loss (`TST-1`…`TST-11`); EXAMPLES.md and KDoc still true; no `.version`, `CHANGELOG.md` or README version change (`DOC-1`…`DOC-3`); `AGENTS.md` and `references/` updated if a rule, a public API or a command changed ([docs-update.md](docs-update.md)).
- [ ] **Scope and nothing local staged.** Nothing unrelated; no new tooling; no suppression, baseline or threshold bump; no tenant values or sample switch (`STY-2`…`STY-4`, `SEC-9`).
- [ ] **Gate green** ([commands.md](commands.md)); UI changes run on a device.

## Working agreement for AI agents

- **Never commit, push (force-push included), rewrite history, open, merge, close, comment on, review or approve a PR or issue, create tags, or publish anything unless you are asked to,** each time. Making a branch when asked is not permission to commit to it.
- **Don't edit these unless the task is about them:** `config/detekt/detekt.yml`; `.github/`; `.version`, `CHANGELOG.md`, `.shiprc`; Gradle plugin and dependency versions; the R8 rules shipped to apps (`universal_components/consumer-rules.pro`, the repo-root `proguard/`), unless your change adds a type that needs a keep rule (`API-2`); the publish and version files (`gradle.properties`, `gradle/maven-publish.gradle`, `gradle/versioning.gradle`, `gradle/wrapper/`).
- **Stage files by name.** Never `git add -A`, `git add .`, `git add -u`, `git commit -a` or `git commit -am`. Never stage `app/src/main/res/values/strings.xml` with real tenant values, a local switch of `app/build.gradle` or `gradle/libs.versions.toml` to the published artifact, or `local.properties` (`SEC-9`).
- **Read before you write:** the `references/` file for the area, the KDoc of the files you touch, and the tests that cover them. When the expected user-facing behaviour is unclear, check `auth0/ui-components-ios` `main` and ask; don't guess. If you can't reach it, say so.
- **Run the gate ([commands.md](commands.md)) before you say a change is done,** and report failures as they are, with the output. Report what you didn't do: skipped steps, device checks you couldn't run, known differences.
- **When a review comment or a spec conflicts with a rule here,** say so with the rule ID rather than silently picking one. Push back only with verified facts; phrase unverified points as questions.
- **Claude Code reads `AGENTS.md` only when there is no `CLAUDE.md`, `.claude/CLAUDE.md` or `CLAUDE.local.md` in the working directory or above.** If you add one, put `@AGENTS.md` in it. Keep every `@name` in `AGENTS.md` and `references/` inside backticks: Claude Code imports a bare `@path`. The files in `references/` are read only when a task needs them, through the links in `AGENTS.md`.
