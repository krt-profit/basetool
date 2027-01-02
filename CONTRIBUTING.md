# Contributing to Profit Basetool

Thanks for taking the time to help improve Profit Basetool — the
squadron-management web app for the *DAS KARTELL* organization.
This document is the entry point for everything around *how* to contribute:
asking questions, reporting bugs, proposing features, sending pull
requests, and the style / quality rules every change is held to.

If you only have a couple of minutes, the very short version is:

1. **Security issues never go into public Issues** — use the confidential
   channel in [`.github/SECURITY.md`](.github/SECURITY.md).
2. **General questions go into
   [GitHub Discussions](https://github.com/krt-profit/basetool/discussions)**,
   not the issue tracker.
3. **Bugs and features go through the
   [issue templates](https://github.com/krt-profit/basetool/issues/new/choose)**.
4. **Pull requests branch from `main`, target `main`**, follow
   [Conventional Commits](#commit-messages), and must pass
   `./gradlew check` + `./gradlew spotlessApply` locally before they are
   pushed.
5. **Every user-visible change adds a changelog fragment** under
   [`changelog.d/`](changelog.d/README.md) instead of editing
   [`CHANGELOG.md`](CHANGELOG.md); the release folds it in (REQ-OPS-051).
6. **Sign the [Contributor License Agreement](CLA.md) once** before
   your first PR, and **add a `Signed-off-by:` trailer
   ([DCO](#developer-certificate-of-origin-dco-sign-off)) to every
   commit** (`git commit -s`).

The rest of this document goes into detail.

---

## Table of Contents

- [Code of Conduct](#code-of-conduct)
- [Project documentation map](#project-documentation-map)
- [Asking questions](#asking-questions)
- [Reporting a security vulnerability](#reporting-a-security-vulnerability)
- [Reporting bugs](#reporting-bugs)
- [Suggesting features](#suggesting-features)
- [Your first code contribution](#your-first-code-contribution)
- [Local development setup](#local-development-setup)
- [Pull requests](#pull-requests)
- [Contributor License Agreement (CLA)](#contributor-license-agreement-cla)
- [Developer Certificate of Origin (DCO) sign-off](#developer-certificate-of-origin-dco-sign-off)
- [Commit messages](#commit-messages)
- [Branch names](#branch-names)
- [Style guides](#style-guides)
  - [Formatting](#formatting)
  - [Java](#java)
  - [Javadoc](#javadoc)
  - [Internationalization (i18n)](#internationalization-i18n)
  - [Frontend / UI](#frontend--ui)
  - [Markdown and documentation](#markdown-and-documentation)
  - [Git and GitHub language](#git-and-github-language)
- [Architectural invariants to know before you change code](#architectural-invariants-to-know-before-you-change-code)
- [Before-you-push checklist](#before-you-push-checklist)
- [License](#license)

---

## Code of Conduct

This project and everyone who participates in it are governed by the
[Contributor Covenant 3.0 Code of Conduct](CODE_OF_CONDUCT.md). By
participating, you agree to uphold it. Report unacceptable behaviour
confidentially to
[lucas.greuloch@gmail.com](mailto:lucas.greuloch@gmail.com).

---

## Project documentation map

Most of the substance lives in dedicated documents. Read the one that
matches what you are about to change *before* you open a PR:

| Topic                                                                                               | Where                                                                                                                                                                            |
|:----------------------------------------------------------------------------------------------------|:---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Project overview, prerequisites and local dev/test stack                           | [`README.md`](README.md)                                                                                                                                                         |
| Release notes and every user-visible change                                                         | [`CHANGELOG.md`](CHANGELOG.md), unreleased entries as fragments in [`changelog.d/`](changelog.d/README.md)                                                                          |
| Security vulnerability reporting, supported versions, scope, safe harbor                            | [`.github/SECURITY.md`](.github/SECURITY.md)                                                                                                                                     |
| Architectural invariants, build/test commands, AI-assistant guardrails                              | [`AGENTS.md`](AGENTS.md)                                                                                                                                                         |
| Role and permission matrix (Basetool roles + contextual `LOGISTICIAN` / `MISSION_MANAGER` grants)       | [`ROLES_AND_PERMISSIONS.md`](ROLES_AND_PERMISSIONS.md)                                                                                                                           |
| Flyway migration conventions (destructive-ops two-phase rule, data migrations, pre-merge checklist) | [`backend/src/main/resources/db/migration/README.md`](backend/src/main/resources/db/migration/README.md)                                                                         |
| "DAS KARTELL" Corporate Design Manual (brand colours, fonts, department palette)                    | [`.claude/skills/das-kartell-design/README.md`](.claude/skills/das-kartell-design/README.md) (binding rules: [`docs/specs/ui-design-system.md`](docs/specs/ui-design-system.md)) |
| Pull-request expectations (template + checklist that ships with every PR)                           | [`.github/PULL_REQUEST_TEMPLATE.md`](.github/PULL_REQUEST_TEMPLATE.md)                                                                                                           |
| Production deployment runbook (host bootstrap, releases, rollback, PAT rotation)                    | [`docs/deployment.md`](docs/deployment.md)                                                                                                                                       |
| Binding requirement specs (`REQ-<AREA>-NNN`) and architecture decisions (ADRs)                      | [`docs/specs/INDEX.md`](docs/specs/INDEX.md), [`docs/adr/README.md`](docs/adr/README.md)                                                                                         |
| Architecture overview (arc42) and archived plans / one-time runbooks                                | [`docs/arc42/README.md`](docs/arc42/README.md), [`docs/archive/README.md`](docs/archive/README.md)                                                                               |
| License                                                                                             | [`LICENSE.md`](LICENSE.md) — GPL-3.0                                                                                                                                             |

AGENTS.md and the SECURITY.md are the two documents that most often
surprise first-time contributors — please read them before touching the
backend security model, the multi-squadron data paths, or anything that
could conceivably leak data across users.

**Working with an AI coding agent.** [`AGENTS.md`](AGENTS.md) (root,
[`backend/`](backend/AGENTS.md), [`frontend/`](frontend/AGENTS.md)) is the one set of agent
instructions, for every agent; `CLAUDE.md` imports it for Claude Code, and the full rules behind its
summaries are in [`docs/agents/`](docs/agents/README.md). Skills live in `.claude/skills/`, each
with a stub under `.agents/skills/`. A change to these files keeps root plus one module
`AGENTS.md` below 32 KiB and every skill paired with its stub — `repo-lint.yml` checks both
(REQ-OPS-055, ADR-0327).

---

## Asking questions

> [!IMPORTANT]
> The issue tracker is **not** a Q&A forum. General questions land in
> [GitHub Discussions](https://github.com/krt-profit/basetool/discussions);
> the [issue-template config](.github/ISSUE_TEMPLATE/config.yml) routes
> "blank" issues there on purpose.

Before asking, please:

- Search the [README](README.md), this document, [AGENTS.md](AGENTS.md),
  and the [CHANGELOG](CHANGELOG.md). Most "why does the build do X?" /
  "how do I run the test stack?" / "what is `owning_org_unit_id`?"
  questions are answered there.
- Search open **and closed** Discussions / Issues for an existing answer.

If none of that helps, open a Discussion with:

- A clear, specific title.
- What you tried and what you observed.
- Versions (commit SHA / release tag) and environment
  (local Gradle, local Compose, local test stack, …).

---

## Reporting a security vulnerability

**Do not open a public Issue, Discussion, or Pull Request for anything
you believe is security-sensitive.** Public disclosure before a fix is
available puts every operator running this project at risk.

Report vulnerabilities confidentially through
**[GitHub Private Vulnerability Reporting](https://github.com/krt-profit/basetool/security/advisories/new)**.
The full policy — supported versions, scope (cross-tenant data access,
auth bypass, optimistic-lock bypass, SSRF, sensitive data in logs,
supply-chain), coordinated-disclosure window, safe-harbor commitment,
how to verify a released container image via Cosign / SLSA / SBOM — is
in [`.github/SECURITY.md`](.github/SECURITY.md).

---

## Reporting bugs

Bugs are tracked as
[GitHub Issues](https://github.com/krt-profit/basetool/issues) via the
[Bug Report template](.github/ISSUE_TEMPLATE/bug_report.yml). The
template asks for everything maintainers normally need: summary, area,
version / commit SHA, environment, reproduction steps, expected vs.
actual behaviour, the **`X-Correlation-Id`** of the failing request, the
affected role, and (for UI bugs) the browser and device class.

Two non-obvious rules worth highlighting:

- **Never include tokens, passwords, email addresses, real names, or JWTs**
  in a bug report. The Self-Check on the template makes you confirm this
  explicitly — please do not check the box if there is sensitive data in
  the issue body.
- **If you found a closed issue that looks like the same problem, open a
  new one** and link the original from the body. Reopening someone
  else's closed issue makes triage harder.

A good bug report includes the correlation ID; with it, maintainers can
go straight to the matching log lines (the `correlationId` MDC field in
the structured `logs/{backend,frontend,ingest}.json`, shipped to Loki)
instead of guessing which request you mean.

---

## Suggesting features

Feature requests use the
[Feature Request template](.github/ISSUE_TEMPLATE/feature_request.yml).
The template intentionally asks for:

- The **problem / use case** (who benefits, in which role).
- A **proposed solution** — UI sketch, API shape, or workflow.
- **Alternatives** you considered and rejected.
- A scope checklist that flags non-obvious follow-on work (Flyway
  migration, role logic, multi-user / multi-squadron isolation,
  responsive UI work, i18n keys in DE + EN, changelog fragment,
  OpenAPI updates, Resilience4j configuration for new backend calls).

If your proposal needs a Flyway migration or touches the role model or
the squadron-scope rules, please link to the relevant sections of
[AGENTS.md](AGENTS.md) so the discussion can move quickly.

Refactors, dependency upgrades, build / CI work, and docs-only changes
use the
[Task template](.github/ISSUE_TEMPLATE/task.yml) instead. A durable rule
the software must always satisfy — as opposed to a feature — goes through
the [Requirement / Spec template](.github/ISSUE_TEMPLATE/requirement.yml);
accepted requirements are recorded as `REQ-<AREA>-NNN` in
[`docs/specs/`](docs/specs/INDEX.md) via PR.

---

## Your first code contribution

Looking for an entry point? Browse the
[open issues](https://github.com/krt-profit/basetool/issues), or open a
Discussion that describes what you would like to work on — that is a
perfectly fine starting point, and it lets a maintainer point you at
something well-scoped before you invest time.

---

## Local development setup

The README is the canonical place. The relevant sections:

- [Prerequisites](README.md#prerequisites) — Java 27 + Docker + Compose, and gitleaks to push.
- [Local development (apps from Gradle)](README.md#local-development-apps-from-gradle) — recommended for active development (apps on the host JVM, dependencies in containers).
- [Full stack via Docker Compose](README.md#full-stack-via-docker-compose) — when you need the whole thing in containers.
- [Running the local test stack](README.md#running-the-local-test-stack) — when you need an isolated stack with throwaway credentials. **Use this every time you spin up a stack from a worktree.** Never re-use the production `.env`, the production `keystore.p12`, or the shared `realm-export.json` — see [AGENTS.md → Testing](AGENTS.md) for the rationale.
- [Running tests](README.md#tests) — Gradle wrapper only, never the IDE test runner.
- [Linting, static analysis and SBOM](README.md#linting-static-analysis-and-sbom) — `./gradlew check`, Checkstyle, SpotBugs, Spotless, CycloneDX.
- **Once per clone:** `git config core.hooksPath .githooks`, which turns on the
  [format and gitleaks gate of every push](#formatting).

### Building an app image

The backend, frontend and ingest images share one Dockerfile, built from the repository root:

```bash
docker build -f docker/app/Dockerfile --build-arg MODULE=backend -t basetool-backend:local .
```

(`docker-compose.build.yml` does the same for all three.) The image build runs `:<module>:bootJar` and
nothing else — tests and linters are CI's job, so a green image says nothing about them. It then
trains the image's AOT cache by starting the application as far as the end of the Spring context
refresh, with stubs for everything a build container cannot reach. **If you add a bean that talks to
a database, Keycloak, Redis or the backend while the context refreshes, the image build fails** with
`[AOT] FAILED: the training run did not complete the context refresh` and the stack trace above it:
give that bean's dependency a stub in the module's `case` branch of the training `RUN` (the existing
ones show the patterns — an unresolvable `aot-training.invalid` host, a JWK set URI instead of an
issuer, a property that skips a startup call). ADR-0209 has the reasons.

`docker build` uses the local default builder, which is **not** the one `release-images.yml` builds
with: that is a `docker-container` BuildKit, and it hands every `RUN` step environment variables the
default builder does not (its `OTEL_*` tracing variables broke the training run on 2026-09-23, and
the training `RUN` now unsets them). When you change the training `RUN` or the base image, build once
the way the release does:

```bash
docker buildx create --name release-like --driver docker-container
docker buildx build --builder release-like -f docker/app/Dockerfile --build-arg MODULE=ingest .
docker buildx rm release-like
```

Hard project rule: **always use the Gradle wrapper** (`./gradlew`).
Never the IDE test runner; never `mvn`; never a system-installed Gradle.
This is what CI runs, this is what every contributor's machine runs,
and "works in the IDE" is not a passing state.

---

## Pull requests

### Workflow

1. Fork (or branch directly if you have push access).
2. Branch off `main` — there is no long-lived `develop` branch.
3. Make focused commits using the [commit-message style](#commit-messages).
4. Run the [before-you-push checklist](#before-you-push-checklist) locally.
5. Open the PR **against `main`**.
6. Fill in [`.github/PULL_REQUEST_TEMPLATE.md`](.github/PULL_REQUEST_TEMPLATE.md) — the template auto-populates the PR body and includes a multi-section checklist (General, Code Quality, Tests, API & Database, Security & Data Isolation, UI / Frontend, Configuration & Dependencies). Tick what applies; sections marked *(if affected)* can stay untouched if your change does not touch that area.
7. Mark the PR as **Draft** and prefix the title with `WIP` while it is in progress.

### CI

The [CI workflow](.github/workflows/ci.yml) runs `./gradlew build --continue
--configuration-cache` on every PR, merge group and push to `main`: on a PR and in a merge group as
three parallel jobs (the backend with its tests in two parts, and everything else) and one that checks
the parts' completeness and coverage, whose verdict is the check *Build, Test & Lint*; on
`main` in one job that takes over the merge group's build cache and writes the caches every other run
reads (REQ-OPS-074). Only that protected push receives the Gradle configuration-cache key. Its
full build serializes projects, uses at most two Gradle workers and has a 120-minute job budget.
The job log samples available memory, free swap and disk space in KiB and the cumulative kernel
OOM kill count every minute. A value of `-1` indicates an unavailable counter. See the
[cache handoff and credential procedure](#gradle-cache-access). The build includes Spotless, Checkstyle,
SpotBugs, the frontend asset linters and JS type check, the full JUnit
suite, and the JaCoCo coverage report. Reports are uploaded as workflow
artefacts so reviewers can download them when investigating a failure.
After a green build it fails the job when a committed `openapi.json` or the
backend's `exchange-relay.openapi.json` differs from the one the build just
generated (`git diff --exit-code`); in CI the generator test already fails on a
stale document instead of rewriting it. An API change must commit its
regenerated documents. **CI must be green before a PR merges** —
there is no "rerun until it passes" allowance.

**The build scripts must stay configuration-cache compatible**, because every
build runs with the cache switched on and strict: `gradle.properties` sets
`org.gradle.configuration-cache=true` for local builds too, and CI passes
`--configuration-cache` as well. `--no-configuration-cache` turns it off for one
run; a task its plugin marks incompatible makes Gradle skip the cache for that
run on its own. The image builds in
`docker/app/Dockerfile` and `docker/keycloak-server/Dockerfile` pass
`--no-configuration-cache`: their context has no git checkout, and the
frontend's `git describe` version probe is a cache problem there. The usual mistakes are a task
action (`doLast`, a `CommandLineArgumentProvider`, a `rename {}`) that reads a
script-level `val` or `project` at execution time — copy the value into a
local inside the task's configuration block first — and a process started at
configuration time (use `providers.exec`). Check a build-script change with
`./gradlew help --configuration-cache` twice (the second run must report
*Reusing configuration cache*) and `./gradlew build -m --configuration-cache`.
Repositories are declared only in `settings.gradle.kts`; a module script that
declares one fails the build (`FAIL_ON_PROJECT_REPOS`).

**The shared build conventions live in `build-logic/`**, an included build
(`pluginManagement { includeBuild("build-logic") }`) of precompiled script plugins, one per
concern (`basetool.java-conventions`, `basetool.quality-conventions`,
`basetool.spring-app-conventions`, …; the full list is REQ-OPS-046). A module script applies the
ones it needs by id in its `plugins {}` block and adds only its dependencies and its own tasks; the
root build has no `subprojects {}` block, so a convention reaches a module only because the module
applies it. Third-party Gradle plugins that a convention needs are applied by the convention, with
their versions from the catalog's `[plugins]` entries; a precompiled script reads the catalog by
alias (`Catalog.kt`), not through `libs.…`. The typed `basetool { }` block of a module sets
`javaRelease` and `nullAwayPackages`. `build-logic/` is a shared image input and the Dockerfiles copy
it; after a change there run the checks above (`help --configuration-cache` twice,
`build -m --configuration-cache`) and `./gradlew spotlessApply`, which also formats its Kotlin.

**A module script names repository files with `layout.settingsDirectory.file|dir(…)`**, never
`rootProject`; `scripts/check-gradle-input-paths.py` (`repo-lint.yml`) fails a script that does. A
library module of an application is named `<app>-<name>` (none exists; the extraction of `backend-exchange` is not implemented, [archived plan](docs/archive/DOMAIN_MODULARISATION_PLAN.md) §5.8): the image-reuse plan
counts its `src/main` as an input of `<app>` only, the SBOM check counts it as shipped inside `<app>`
(which must declare it as an `implementation` project dependency), and `<app>`'s JaCoCo report and floors
include its classes and tests (REQ-OPS-047).

**Each module declares its own quality settings** in `<module>/build-settings.properties`:
`test.maxHeap`, the JaCoCo floors `coverage.instruction` / `coverage.branch` and the PIT
patterns `mutation.targetClasses` / `mutation.targetTests`, each required as soon as the
module applies the plugin that reads it. Nothing has a default — a new module without the
file fails configuration (REQ-OPS-037), and the Dockerfiles copy the file beside each
module's `build.gradle.kts`.

**Dependency updates** are surfaced by the weekly
[refresh-versions workflow](.github/workflows/refresh-versions.yml), which runs
`./gradlew refreshVersions -PrefreshVersions`. The flag is what applies the
refreshVersions plugin; without it the task does not exist, because the plugin
is not configuration-cache compatible and is kept off every other build. The
run annotates `gradle/libs.versions.toml` and recreates an empty, gitignored
`versions.properties` — do not commit that file. Ruff, shfmt and Node.js, which
Gradle takes from their publishers, get their proposals from
[native-tool-updates](.github/workflows/native-tool-updates.yml) instead
(see [Dependency verification](#dependency-verification)). Why an entry is held, pinned
or floored is recorded in [`docs/dependency-pins.md`](docs/dependency-pins.md),
not in a comment beside the entry (ADR-0214); update its row in the PR that changes the entry.

<a id="dependency-verification"></a>**Dependency verification** ([ADR-0208](docs/adr/0208-gradle-verifies-every-dependency-against-a-committed-sha-256.md),
REQ-OPS-034). Every jar, POM and Gradle module file the build resolves must
match a SHA-256 in `gradle/verification-metadata.xml`; anything else fails the
build with *Dependency verification failed*. So **the pull request that changes
what Gradle resolves** — a catalog bump, a new or removed dependency, a plugin,
a Gradle-managed tool version such as Checkstyle or google-java-format —
**regenerates that file in the same commit**:

```bash
GRADLE_USER_HOME="$(mktemp -d)" ./gradlew --write-verification-metadata sha256 help build :frontend:compileE2eJava
```

Use an **empty Gradle user home**, as above: on a warm cache the writer never
sees the parent POMs, BOMs and module files behind what the cache already
holds, and CI on a cold cache then fails on them (30 components at
introduction). It downloads everything once, about ten minutes. `help` makes
the writer resolve every configuration of every project; `build` adds what
tasks resolve only while running (Spotless's formatters, the Node.js archive). Review the diff for *which* coordinates were added — that is the
trust you are extending. The command only adds entries; to drop stale ones,
delete the `<components>` element first and regenerate (optional; an unused
entry does no harm).

- **The included build `build-logic/` is covered by the same file** (Gradle uses the current
  build's metadata and ignores any file of an included build). What its Kotlin DSL plugin and the
  convention plugins' classpath resolve — the Kotlin compiler artifacts and the Gradle plugins with
  their transitive jars — is written by the same command, and a bump of a plugin version in the
  catalog's `[plugins]` section changes it.
- **The Node.js archive is per operating system.** The file carries the
  `win-x64` and `linux-x64` entries. On another platform add yours once with
  `./gradlew --write-verification-metadata sha256 :frontend:nodeSetup`.
- **Ruff and shfmt are per operating system too** (REQ-OPS-058). The file carries
  their Windows and Linux x86-64 release binaries, resolved from the vendors'
  GitHub releases.
- **Ruff, shfmt and Node.js are bumped by
  [`native-tool-updates.yml`](.github/workflows/native-tool-updates.yml)**
  (REQ-OPS-059), because neither Dependabot nor refreshVersions sees an Ivy
  module. Every Monday it opens one pull request that moves each of them to its
  newest stable release at least a week old (a Node.js security release at once,
  Node.js within the major line the catalog pins). It writes both platforms'
  entries from the SHA-256 the publisher states — the GitHub release asset
  `digest`, nodejs.org `SHASUMS256.txt` — and puts a reformat by a new formatter
  into a commit of its own, listed in `.git-blame-ignore-revs`. Closing that pull
  request unmerged refuses its versions. A bump by hand, such as a new Node.js
  major line, takes both platforms' entries from those published digests too,
  never from what `--write-verification-metadata` downloads. The proposal and
  publishing jobs must independently verify [release evidence](docs/dependency-pins.md#verifying-ci-tools)
  before changing pins. Apply the same checks to manual updates.
- **If CI still fails verification on a coordinate your machine never
  complained about**, the command ran on a warm cache somewhere; run it again as
  written, or in a Linux container, and commit what it adds.
- **The reverse happens too: a warm local cache can need entries a cold one
  never fetches.** On 2026-09-23 a local `:frontend:test` failed on the POMs of
  okhttp 5.5.0 and okio 3.18.1, which the file lacked because the cold-cache run
  had resolved those modules from their Gradle module files alone. Run
  `./gradlew --write-verification-metadata sha256 <the failing task>` on the
  machine that fails, compare each added SHA against the file on Maven Central
  (its published `.sha1` must match too), and commit the additions.
- **Dependabot** only manages GitHub Actions, Docker images, the npm packages of
  the frontend and of the markdownlint tool and the CI's Python tools here, none
  of which Gradle resolves. A compose image bump is
  completed on its branch by `dependabot-compose.yml`, which commits the
  regenerated Quadlet units (ADR-0215). A Dependabot *security
  update* for a Gradle dependency, should one ever be opened, fails verification
  until a maintainer pushes the regenerated file to its branch.
- `refresh-versions.yml` changes no version and needs nothing; the PR that
  takes one of its proposals regenerates the file. `native-tool-updates.yml`
  writes the entries of the versions it proposes itself.

The `main` ruleset makes nine checks **required**: *Build, Test & Lint*
([`ci.yml`](.github/workflows/ci.yml)), the two CodeQL jobs *Analyze
(java-kotlin)* and *Analyze (actions, python, js)*
([`codeql.yml`](.github/workflows/codeql.yml)), *Commit & repo gates*
([`commit-gates.yml`](.github/workflows/commit-gates.yml): the Gradle
wrapper checksum, the DCO sign-off of every commit, the gitleaks secret
scan and the Flyway version numbering; gitleaks reads `.gitleaks.toml`
from the **base** commit, so an allowlist change takes effect from the
next PR on), *Dependency review*
([`dependency-submission.yml`](.github/workflows/dependency-submission.yml), on every PR) and the
four jobs of
[`repo-lint.yml`](.github/workflows/repo-lint.yml), split by
toolchain: *Linters* (shellcheck, actionlint, zizmor, hadolint),
*Repository gates* (Quadlet drift, ADR numbering and registry, the cosign
signer identity, image pins, dashboards, log masking, ansible-lint, …),
*Self-tests* (the operational scripts' suites) and *Container checks*
(Prometheus rules and config, Alertmanager, Alloy, Loki, the edge nginx,
the Keycloak issuer). Every repo-lint check is a step named `<check> / …` and runs
even when an earlier one failed, so the job log lists every finding.
The workflow runs on PRs, in merge groups and nightly on `main`, not on a push.
Further PR checks run alongside (some only when their paths are
touched) and are expected to pass:
[`vulnerability-scan.yml`](.github/workflows/vulnerability-scan.yml),
[`deploy-script.yml`](.github/workflows/deploy-script.yml) and
[`keycloak-provisioner.yml`](.github/workflows/keycloak-provisioner.yml).
[`cache-janitor.yml`](.github/workflows/cache-janitor.yml) is housekeeping,
not a check: after each CodeQL run on `main`, daily and when a PR closes it deletes
Actions caches nothing will read again — superseded CodeQL dependency caches,
every Gradle cache on `main` but the newest `gradle-home-` entry per runner platform
and the extracted bundles it was saved or restored with
([`prune_gradle_caches.py`](.github/scripts/prune_gradle_caches.py); anything
touched in the last two hours stays, for runs in flight) and a closed PR's caches —
so the repository stays under GitHub's 10 GB cache cap and the Gradle caches
are not evicted. It warns in the run when the total is
still above 8 GiB afterwards. [`dependency-submission.yml`](.github/workflows/dependency-submission.yml)
submits the resolved Gradle dependency graph on every push to `main`, so
GitHub's dependency graph and Dependabot alerts see the Java dependencies at
all. Internal pull requests submit their own graph for comparison. Forks use manifests.

Tools a workflow installs outside Gradle are pinned by hash too: Python
packages come from `--require-hashes` requirement files in
[`.github/requirements/`](.github/requirements/) (zizmor, PyYAML, Jinja2,
ansible-core with ansible-lint), each compiled from the `<name>.in` beside it
(the top-level pins, such as `ansible-core` plus `ansible-lint`) with
`uv pip compile .github/requirements/<name>.in --universal --generate-hashes --python-version 3.14 --no-annotate -o .github/requirements/<name>.txt`.
Keep the header uv writes: Dependabot's `uv` entry recompiles a `.txt` from its
`.in` and reads `--universal` and `--python-version` from that header, so a file
without it would be recompiled for another Python. markdownlint-cli comes from
the lockfile in [`.github/tools/markdownlint/`](.github/tools/markdownlint/)
through `npm ci` (Dependabot proposes its bumps; by hand,
`npm install --package-lock-only` there). [Ansible](ansible/README.md) runs in an isolated
controller with all collection versions and digests locked in `ansible/collections.lock.json`. No workflow runs `npx --yes`
or an unpinned `pip install`. The pins Dependabot cannot see are listed, with how
each one moves, in [`docs/dependency-pins.md`](docs/dependency-pins.md) →
*Pins outside Dependabot*.

Workflow changes follow the same bar as code: every `uses:` pinned to a full
commit SHA (the repository's Actions policy refuses anything else), every
`actions/checkout` with `persist-credentials: false`, permissions declared
per job and no wider than the job uses, and no `${{ }}` expression pasted
into a `run:` script — pass it through `env:`. `zizmor` in repo-lint checks
all four; a finding you accept goes into `.github/zizmor.yml` with its
reason.

The Playwright end-to-end suite ([`e2e.yml`](.github/workflows/e2e.yml))
runs on a PR **only when it carries the `e2e` label and is not a draft** (and once a day on
`main`; GitHub starts scheduled runs hours after their cron time, so none
of this repository's schedules is a clock time). A PR runs the whole suite on Chromium and the
tests tagged `browser-sensitive` on Firefox and WebKit; the daily run covers everything on all three
(ADR-0498). Maintainers apply the label to any PR that touches frontend
flows, auth / session, controllers or migrations; ask for it if your PR
does.

Locally, `./gradlew :frontend:e2eTest` builds and boots its own stack under an image tag and a
compose project name derived from your checkout's path, so parallel checkouts never test each
other's code, and it refuses to start if the page the stack serves is not your checkout's build
(`ServedBuildCheck`). The stack is the dev profile's eight services — both databases, both Redis instances, the
backend, the frontend, the ingest gateway and the sandbox Keycloak with the SPI and the login theme —
with the realm `scripts/build-sandbox-realm.py` generates (ADR-0225). Ports are fixed, so only one
E2E stack (or the exchange sandbox) runs on a machine at a time; a second one fails at start-up and
names the stack holding port 18081.

The CycloneDX SBOMs are a release artefact, not a build output: they are
regenerated and committed only by the
[release-prepare workflow](.github/workflows/release-prepare.yml) (or on
demand via `./gradlew :<module>:cyclonedxBom`), never by `./gradlew build`.
Both SBOM tasks are untracked — never `UP-TO-DATE`, never `FROM-CACHE`,
because the plugin's inputs do not see project dependencies — and every
`cyclonedxBom` is finalized by `verifyCyclonedxBom`, which fails unless the
BOM lists exactly the module's resolved runtime classpath (REQ-OPS-025). CI
runs the four SBOM tasks on every PR for that check; the regenerated files
are not committed there.

CodeQL additionally runs weekly. Dependencies are checked against the
GitHub Advisory Database, not the NVD (REQ-OPS-054, ADR-0325):

- **Every PR** runs *Dependency review* in the
  [Dependency Graph workflow](.github/workflows/dependency-submission.yml): it
  rejects new HIGH or CRITICAL advisories in every scope. The required check
  evaluates the outcomes of resolution, submission and review. Forks require manifest review.
  The merge queue requires the three workers to be skipped deliberately. See the
  [dependency review guide](docs/dependency-review.md) for graph verification.
- **Daily, and on PRs and `main` pushes that touch the build files, the
  catalog or a lockfile**, the
  [Vulnerability Scan](.github/workflows/vulnerability-scan.yml) builds the
  four CycloneDX SBOMs and runs Trivy over them and over the npm lockfiles
  (dev dependencies included). A HIGH or CRITICAL finding with a fixed version
  fails its `Scan <target>` step. Both internal and fork PRs and manual runs on
  other refs use read-only tokens. Only pushes, scheduled runs and dispatches
  on protected `main` upload SARIF to the Security tab under
  `trivy-deps-<target>`. A failed scheduled scan opens the issue
  *Scheduled vulnerability scan failed*.
- **The same workflow scans every digest-pinned image of the Quadlet units**,
  advisory, under `trivy-image-<repository>`. When the database units pin different
  PostgreSQL images, Keycloak keeps `trivy-image-postgres` and the backend uses
  `trivy-image-postgres-backend`. Retire a dropped category on protected `main`
  with `retire_categories` to close its remaining alerts (ADR-0460). When the
  clusters share a pin again, verify the shared scan before retiring the backend category.
- **Dependabot alerts** report a new advisory against `main` between scans.

If your change introduces a finding, expect to address it before merge.

<a id="trivy-ignores"></a>**Accepted findings expire, and renewing one is a review.** An
advisory that does not apply goes into [`.github/trivy/ignore.yaml`](.github/trivy/ignore.yaml)
with its `id`, `purls` (or `paths`) narrowed to the affected package, a `statement` saying why it
does not apply, and an `expired_at` no more than six months out; from that day on the scan fails on
the finding again. To renew one, re-check the advisory and the version the build resolves now
(`./gradlew :<module>:dependencyInsight --dependency <artifact> --configuration runtimeClasspath`),
then move `expired_at` and bring the `statement` up to date in one PR that names each advisory. No
longer applicable: delete the entry and fix the dependency instead.

#### Gradle cache access

Run `python3 .github/scripts/test_gradle_cache.py` and
`bash .github/scripts/test_take_over_build_cache.sh` after changing any Gradle setup. Repo Lint
runs both. Internal pull requests, forks and manual runs can restore task outputs without a
configuration-cache key. The merge queue uploads only the task outputs it added. The protected
`main` push checks the repository, event, commit and successful conclusion before consuming them.
Read the takeover count or the full-build notice in that job. A cache miss requires no intervention.

Run `python3 scripts/check-frontend-test-cache.py` when changing the frontend boot archive or
the license test inputs. The probe uses the wrapper, a temporary frontend build directory and a
separate cache. It expects a cache hit after changing only archive metadata, then verifies that
missing and extra libraries fail the real license assertion. The regular test reports stay in place.

**Moving the key is a separate owner operation.** Removing input references limits normal job use.
A repository secret remains available to other workflows that request it. To enforce isolation
at GitHub, create a dedicated environment limited to the `main` branch, with no tag rule. Provision
a fresh `GRADLE_ENCRYPTION_KEY` there and bind only the `main` job of `ci.yml` to it in a reviewed
change. Update `check_ci_build_jobs.py` to require that exact environment on that job alone.
After a successful protected push, check the environment deployment and the Gradle cache summary,
drain older runs and remove the repository secret. Never print the key. If the new binding fails,
run without configuration-cache sharing while repairing the environment.

### Review and merge

- PRs are reviewed by maintainers; non-trivial changes typically need at least one approving review.
- Reviewers are requested automatically from [`.github/CODEOWNERS`](.github/CODEOWNERS). That file is **review routing, not access control** — an entry there grants nobody any permission. It also documents which surfaces the project treats as high-risk: the release and deploy path, the Gradle build and dependency pins, the binding specs and ADRs, the role matrix, the licensing and security documents, and the security-critical application code (authorization config, Flyway migrations, the Keycloak SPI and theme). If you touch one of those, expect the review to be closer. Note that in CODEOWNERS **the last matching rule wins** — rules do not accumulate the way `.gitignore` patterns do — so add new stanzas from broad to narrow and never re-broaden further down the file.
- Reviewer comments are not blockers by default — please respond to them, even if your response is "I disagree, here is why".
- Maintainers merge with a **merge commit** (the queue's merge method), so the commits of the branch stay on `main` as they were signed and signed off, under one merge commit per PR. Keep the commits of a branch meaningful, each with a Conventional Commit subject: they are what `git log` and the release notes show.
- Do not force-push to a PR branch once review has started unless a reviewer asks you to; prefer additional commits. A PR no longer needs `main` merged into it to stay mergeable, so do not add *Merge origin/main* commits unless a real conflict requires it.
- **`main` is advanced only through the GitHub merge queue** ([ADR-0246](docs/adr/0246-pull-requests-merge-through-a-merge-queue-not-the-strict-up-to-date-policy.md), `REQ-OPS-044`). Once the required checks pass on the PR head, `gh pr merge <number> --merge` (or the *Merge when ready* button) enqueues it. The queue builds `main` plus your PR and merges only if that combination is green, one PR per group, so there is no *Update branch* round and a PR is never `BEHIND`. Do not push to a queued PR: a push removes it from the queue. If a group fails, the PR leaves the queue; fix it and enqueue it again.
- A workflow that must report in the queue triggers on `merge_group` and reads its base from `github.event.merge_group`, never from `github.base_ref` or `github.event.pull_request`. Every required check runs on `merge_group` itself — there are no shim jobs that answer a context without checking ([ADR-0315](docs/adr/0315-the-small-required-gates-run-as-one-job-and-for-real-in-the-merge-group.md)); `e2e.yml` never gets a `merge_group` trigger.

---

## Contributor License Agreement (CLA)

Before Your first contribution is merged, You must sign the
[Profit Basetool Individual Contributor License Agreement](CLA.md).

The CLA grants the Project Maintainers a perpetual, worldwide,
royalty-free license to distribute Your contributions under GPL-3.0
and any later GPL-compatible license the Project may adopt, together
with a parallel patent license to defend the Project against IP
claims. **You retain copyright in Your contributions** — the CLA does
not transfer ownership.

The CLA is signed **once** and covers all of Your present and future
contributions to the Project unless and until You explicitly withdraw.
There are two signing paths, both documented in
[§ 11 of the CLA](CLA.md#11-how-to-sign):

- **Signature PR** — open a PR titled `cla: sign — <your-github-handle>` that appends Your name, GitHub handle, commit email, the current date in ISO-8601, and the CLA version to [`docs/cla-signatures.md`](docs/cla-signatures.md). Include the verbatim acceptance sentence from § 11 in the PR description.
- **CLA-Assistant** — if the maintainers have enabled [CLA-Assistant](https://cla-assistant.io/) on the repository, sign electronically by adding a single comment to Your first PR; follow the in-PR instructions.

If You contribute on behalf of an employer or other legal entity, a
separate **Entity CLA** is required. Contact
[lucas.greuloch@gmail.com](mailto:lucas.greuloch@gmail.com) to obtain the
template. Until the Entity CLA is countersigned, Your employer-funded
contributions cannot be merged.

A pending PR from an author without a signed CLA will be put on hold
until the CLA is signed; maintainers will leave a friendly reminder
comment linking to the signing instructions. This is not a punishment —
it just means the Project cannot legally accept Your code yet.

### What about contributions to non-code areas?

The CLA applies to **every** Contribution as defined in § 1 of the
CLA — source code, build configuration, Flyway migrations, Keycloak
theme assets, documentation, translations, GitHub Actions workflows,
issue comments that the maintainers later commit verbatim, and so on.
The bar for "needs a signed CLA" is "the change ends up in a commit on
`main` under Your authorship," not "it touches Java code."

Typo-fix PRs and other trivial changes still require a signed CLA,
purely to keep the rule unambiguous. The signing procedure takes about
two minutes; once done, it is never needed again.

---

## Developer Certificate of Origin (DCO) sign-off

In addition to the one-time CLA, **every individual commit** in a
pull request must carry a `Signed-off-by` trailer that certifies the
[Developer Certificate of Origin, version 1.1](https://developercertificate.org/).

### Why both a CLA and a DCO?

- The **CLA is a one-time legal grant** signed once per contributor. It defines the IP terms under which the Project may use Your code in perpetuity.
- The **DCO sign-off is a per-commit attestation** that this specific commit is Your own work (or third-party work You are allowed to forward). It is much lighter-weight than the CLA and easy to audit — every commit either has a `Signed-off-by:` line or it does not.

Together they give the Project a clear legal foundation (CLA) and a
verifiable per-contribution chain of custody (DCO) without slowing
contributors down on each PR.

### What the DCO certifies

By adding a `Signed-off-by` line to a commit, You certify that:

> **Developer Certificate of Origin, Version 1.1**
>
> (a) The contribution was created in whole or in part by me and I
> have the right to submit it under the open-source license indicated
> in the file; or
>
> (b) The contribution is based upon previous work that, to the best
> of my knowledge, is covered under an appropriate open-source license
> and I have the right under that license to submit that work with
> modifications, whether created in whole or in part by me, under the
> same open-source license (unless I am permitted to submit under a
> different license), as indicated in the file; or
>
> (c) The contribution was provided directly to me by some other
> person who certified (a), (b), or (c) and I have not modified it.
>
> (d) I understand and agree that this project and the contribution
> are public and that a record of the contribution (including all
> personal information I submit with it, including my sign-off) is
> maintained indefinitely and may be redistributed consistent with
> this project or the open-source license(s) involved.

The canonical text lives at <https://developercertificate.org/>.

### How to sign off

Pass `-s` to `git commit`:

```bash
git commit -s -m "feat(missions): add CSV export of mission roster"
```

That appends a trailer of the form
`Signed-off-by: Your Name <you@example.org>` to the commit message.
The name and email **must** match Your `git config user.name` and
`user.email` and must be a real, reachable identity — anonymized
addresses or `noreply` aliases are not accepted as DCO sign-off,
because they cannot be matched against Your CLA signature.

To sign off **every** future commit in this repository automatically,
opt in once:

```bash
git config format.signOff true
```

### Retroactively signing off existing commits

If You have already made commits without `-s`, rewrite them before
pushing:

- **Last commit only:**

  ```bash
  git commit --amend --signoff --no-edit
  ```
- **All commits since branching from `main`:**

  ```bash
  git rebase --signoff main
  ```

Force-push the rewritten branch with
`git push --force-with-lease origin <your-branch>` to update the PR.
Never force-push to `main` itself.

### Enforcement

The `dco /` step of the *Commit & repo gates* job
([`.github/workflows/commit-gates.yml`](.github/workflows/commit-gates.yml))
runs on every pull request and in the merge queue and verifies that every
commit in the PR carries a `Signed-off-by` trailer whose name and email
match the commit's author (case-insensitive on the email). Merge commits
(two or more parents) and commits authored by well-known bots (Dependabot,
refreshVersions, GitHub Actions, Renovate, the `basetool-release` App) are
skipped; the exact bot addresses are the `bot_emails` list in the workflow.

If the check fails:

1. Fix it with the rebase / amend commands above.
2. `git push --force-with-lease origin "$(git branch --show-current)"` to refresh the PR.
3. The check re-runs automatically.

We block at **merge** time (the check is a required status check in
the `main` branch ruleset), not at commit time. If You
forget the `-s` flag a few times, the rebase fix is one command — no
harm done.

> [!NOTE]
> The DCO requirement applies to commits authored **after** this
> policy lands. Pre-existing commits in `main` are grandfathered in
> and do not need to be retroactively rewritten — `git log` history
> stays as it is.

---

## Commit messages

The repository follows **[Conventional Commits](https://www.conventionalcommits.org/)**.
The subject of the merge commit is generated by GitHub; the rules below apply to every
commit of the branch and to the PR title.

### Format

```
<type>(<scope>): <short summary>

<optional body>

<optional footer(s)>
```

- **`<type>`** — one of `feat`, `fix`, `chore`, `refactor`, `docs`, `test`, `style`, `build`, `ci`, `perf`. Add a `!` (e.g. `feat!`) for breaking changes, or use a `BREAKING CHANGE:` footer.
- **`<scope>`** — short identifier of the affected area. Recent history uses scopes such as `catalogue`, `ops`, `orders`, `bank`, `exchange`, `deploy`, `monitoring`, `ui`, `deps`. Look at `git log --oneline` for live examples; pick the closest existing scope rather than inventing a new one.
- **`<short summary>`** — imperative mood (*"add foo"*, not *"added foo"* or *"adds foo"*), lower-case start, no trailing period, ≤ 72 characters including the prefix.
- **Body** — explain the *why*. Reference Issues / PRs (`closes #123`, `refs #456`). Keep lines ≤ 100 characters.
- **Footer** — `BREAKING CHANGE:` (with a colon), `Co-authored-by:`, and — required on every commit — the `Signed-off-by:` trailer from `git commit -s` (see [DCO sign-off](#developer-certificate-of-origin-dco-sign-off)). A commit an AI agent authored also names the agent and its model, e.g. `Co-Authored-By: Codex <Model> <noreply@openai.com>` ([`docs/agents/git-and-commits.md`](docs/agents/git-and-commits.md)).

### Examples (taken from real history)

```
feat(multi-tenant): make Basetool multi-squadron capable
fix(db/V80): drop+recreate mission_participant FK around IRIDIUM UUID swap
chore(multi-tenant): Phase 7 part 1 - stop writing legacy job_order.squadron VARCHAR
fix(frontend/orders): relay the material fetch through the member's bearer
refactor(logging): replace [DEBUG_LOG] markers with debug-level logging
docs(github): translate issue and PR templates to English
chore(deps): refreshVersions proposals
```

> [!NOTE]
> The Conventional Commits format **replaces** the older
> `[FEATURE – X]` / `[BUG – X]` prefix scheme that earlier versions of
> this guide described. Do not use the bracket-prefixed style any more.

---

## Branch names

There is no strict naming policy, but a useful convention is:

```
<type>/<short-kebab-case-description>
```

Examples: `feat/squadron-switcher-ui`, `fix/orders-material-relay`,
`chore/refresh-versions-may`. Avoid embedding issue numbers in branch
names — they go into commit messages and PR descriptions instead.

The `main` branch is the only long-lived branch. There is no `develop`
and no `staging/*`. Releases are cut by a maintainer in two phases:
[`release-prepare.yml`](.github/workflows/release-prepare.yml) (manual
dispatch with the version) cuts `## [Unreleased]` into the version
section, regenerates the SBOMs and opens a short-lived `release/vX.Y.Z`
PR; merging it lets
[`release-publish.yml`](.github/workflows/release-publish.yml) tag the
merge commit `vX.Y.Z` and publish the GitHub Release, which in turn
builds the signed images. Nobody hand-pushes a tag. What happens after
that — promotion to `:stable` and the host rollout — is in
[`docs/deployment.md`](docs/deployment.md).

---

## Style guides

### Formatting

Every file a formatter owns has one format, whoever or whatever writes it
(REQ-OPS-058, [ADR-0390](docs/adr/0390-every-formatter-runs-from-spotless-and-a-pre-push-hook-holds-every-agent-to-it.md)).

- **`./gradlew spotlessApply` formats the repository** and is mandatory
  before every push; `./gradlew spotlessCheck` fails on any file it would
  change, and `check` runs it.

  | Files | Formatter | Settings |
  | --- | --- | --- |
  | Java, every source set | google-java-format | Google style |
  | Gradle Kotlin scripts, `build-logic` | ktfmt | Google style |
  | JSON | Gson | two spaces |
  | Python | Ruff | [`ruff.toml`](ruff.toml) |
  | Shell scripts, `.githooks/*` | shfmt | [`.editorconfig`](.editorconfig) |
  | CSS and JS of the frontend, the Keycloak theme and `docs/exchange/assets` | Prettier | [`.prettierrc.json`](.prettierrc.json) |
  | YAML, Markdown, `.properties` | whitespace and final newline | — |

- **Ruff and shfmt are verified release binaries** that Gradle installs
  under `build/tools/` on first use, for Linux and Windows on x86-64. Do
  not format with another version or other options.
- **A file no formatter owns follows [`.editorconfig`](.editorconfig)**:
  UTF-8, LF, the indentation of its type, a final newline, no trailing
  whitespace.
- **The push gate.** Run `git config core.hooksPath .githooks` once per
  clone. The versioned `pre-push` hook scans the pushed commits with
  gitleaks and runs `./gradlew spotlessCheck`, and refuses a push that
  carries commits while either fails or gitleaks is not on `PATH`; do not
  skip it with `--no-verify`.

### Java

- **Google Java Style** is the baseline, enforced by Checkstyle
  (`config/checkstyle/google_checks.xml`).
- **Spotless** auto-formats Java sources with google-java-format as part
  of [`spotlessApply`](#formatting). Spotless is wired into `check` with
  `isEnforceCheck = true`, so unformatted code fails CI.
- **Checkstyle** runs with `maxWarnings = 0`. **Every** new or changed
  warning in the changed code must be fixed; do not silence findings
  with `@SuppressWarnings` / `@SuppressFBWarnings` / Checkstyle
  suppressions unless the rule is genuinely wrong for that specific
  call site. The justification then goes into
  `@SuppressFBWarnings(justification = "...")` where the annotation has
  that attribute, otherwise into the commit message and the PR — never
  into a code comment.
- **Size ratchet** (REQ-OPS-048, ADR-0267): a production Java file has at
  most 1,000 lines and a method at most 150. Files that were larger are
  allow-listed in `google_checks.xml` at their size (`fileLength<Class>`,
  `methodLength<Class>`). Never raise or add an entry; when you shrink a
  listed file, lower its entry or remove it.
- **Test and e2e sources** get one Checkstyle rule only,
  `InvalidJavadocPosition` (`config/checkstyle/javadoc_position.xml`,
  ADR-0222): a Javadoc directly above another Javadoc fails `check`.
  Move the orphaned block back onto the member it describes.
- **Javadoc plus short technical comments, no history** (ADR-0214).
  Javadoc is short, precise and carries no history; a technical comment
  states an invariant, format or unit the code cannot, in a line or two.
  No `TODO`, no commented-out code; the reasoning behind a change goes
  into the commit message and the PR.
- **SpotBugs** runs as part of `check`. Same rule: no new findings on
  top of pre-existing ones.
- **Constructor injection only**, ideally via Lombok
  `@RequiredArgsConstructor`. No field `@Autowired`
  (`ArchitectureTest.noFieldIsAutowired`); a MapStruct abstract mapper
  takes its collaborators through package-private `@Autowired` setters.
- **Records** for DTOs and immutable config wrappers; no equivalent
  POJOs.
- **Lombok** — lean on it (`@Slf4j`, `@Getter`, `@Setter`, `@Builder`,
  `@RequiredArgsConstructor`, `@NoArgsConstructor`, `@AllArgsConstructor`,
  `@Data`) to avoid boilerplate.
- **Loggers** exclusively via `@Slf4j` (`@JBossLog` in `keycloak-spi`) —
  never `LoggerFactory.getLogger(...)` or `System.out` in `src/main`;
  `lombok.config` and the `logging-facade` CI job enforce it (ADR-0193).
  Tests that capture a logger to assert on its output are the exception.
- **Modern Java** — switch expressions, pattern matching, sealed classes
  where exhaustiveness genuinely helps.
- **JetBrains annotations** (`@NotNull`, `@Nullable`, `@Contract`,
  `@Unmodifiable`) only where the code actually establishes the contract
  — see [`docs/agents/java-conventions.md`](docs/agents/java-conventions.md)
  for the exact rules.

### Javadoc

Javadoc is **gate-enforced** via Checkstyle (`MissingJavadocType`,
`MissingJavadocMethod`, `SummaryJavadoc`, `InvalidJavadocPosition`,
`JavadocParagraph`, `AtclauseOrder`). The rules:

- **Every** new / changed class, interface, enum, record, and
  public/protected method needs Javadoc — including trivial
  getters/setters (document at the field level for Lombok-generated
  members).
- Javadoc must describe the *actual* behaviour, parameters, return
  values, side effects, thrown exceptions, and non-obvious invariants
  of the specific code it annotates.
- **Generic boilerplate is forbidden.** Phrases like *"Gets the value"*,
  *"Returns the result"*, *"Does something"*, *"Helper method"*, or just
  restating the method name in prose are not acceptable. If you cannot
  write a concrete, code-specific sentence, read the implementation
  again until you can.
- Always update the `@author` tag for substantial changes but retain
  earlier authors.
- Use the `@since` tag with the release version when adding new public
  API.

### Internationalization (i18n)

- **Every** user-visible string comes from
  `frontend/src/main/resources/messages_de.properties` /
  `messages_en.properties`. No exceptions —
  labels, buttons, tooltips, error messages, flash messages, alerts,
  placeholders, titles. No hardcoded text in HTML, JS, or Java.
- **German umlauts in `.properties` files MUST be encoded as `\uXXXX`**
  — e.g. `\u00e4` for `ä`. This is a hard rule, enforced by review.
- **German umlauts in Markdown files MUST be literal UTF-8 characters.**
  Never use `\uXXXX` outside `.properties`.
- New keys land in both `messages_de.properties` and
  `messages_en.properties`; the build derives the fallback
  `messages.properties` from the German bundle (`:frontend:generateDefaultMessages`).

### Frontend / UI

The UI follows the *DAS KARTELL* Corporate Design Manual strictly — see
[`.claude/skills/das-kartell-design/README.md`](.claude/skills/das-kartell-design/README.md)
(a git submodule that follows the design system's `main`: run `git submodule update --init
--remote .claude/skills/das-kartell-design` if it is empty or stale, ADR-0259), the
binding rules in [`docs/specs/ui-design-system.md`](docs/specs/ui-design-system.md)
and [`frontend/AGENTS.md`](frontend/AGENTS.md). Highlights:

- **Brand colour** `#E77E23` (orange). Logo only in this orange, white,
  or black.
- **Surfaces** the website's Design 3.0: canvas `#0D0F12`, box `#1A1E24`, tile `#20252C`, bar
  `#14171C`, control `#2F3640`; radii by role — boxes 10 px, tiles 8 px, controls 6 px, inner
  elements 4 px (dark-mode aesthetic).
- **Type** `Lato` only (Light 300 standard, Bold 700 emphasis). Headlines are
  Lato **Bold + uppercase only** with display letter-spacing (~0.05em) — there is
  no separate display face (Audiowide/Ethnocentric retired 2026-06).
- **Department colours** are semantic and frozen (REQ-UI-005) —
  Raumüberlegenheit `#37BBC0`, Forschung `#355DDC`, Sub-Radar `#A3000A`,
  Marinekorps `#7A5E96`, Profit `#239E33`, Search and Rescue `#FFD23F`.
  Use the official token names (`--color-dept-*`), never the deprecated
  `combat` / `research` / `marine` aliases.
- **Never** use `confirm()`, `alert()`, or any native browser dialog.
  Build a KRT-styled modal or toast instead.
- **Responsive design is mandatory across four device classes.** Wide layouts begin at
  1440 px. Touch controls have an effective hit area of at least 44 px, with a 32 px
  floor for the declared dense controls. Cap long-form text at `max-width: 80ch`.
  See [REQ-UI-009](docs/specs/ui-design-system.md) for all breakpoints and exceptions.
- **Live update is binding** — every create / update / delete / toggle /
  reorder / filter / paginate interaction updates the DOM in place via
  `krtFetch`, with **no** full-page reload on success, and on shared
  surfaces a peer's change reaches the other viewers without a reload
  ([`docs/specs/frontend-ajax-mutations.md`](docs/specs/frontend-ajax-mutations.md)).
- **DOM `data-version` propagation** — when an entity is updated via
  AJAX, the new `version` must propagate to **every** related element in
  the same context (edit buttons, modals inside the same `<tr>` /
  container). A missed `data-version` becomes a 409 on the user's next
  click.

### Markdown and documentation

- Wrap lines around 80 characters in long-form prose; tables and code
  blocks are exempt.
- Use Markdown headings hierarchically (no jumping from `##` to `####`).
- Code samples in fenced blocks with a language hint (` ```java`,
  ` ```bash`, ` ```yaml`).
- Cross-link to other docs in the repo with relative paths so links
  work both on GitHub and in a local checkout.
- The
  [`docs/`](docs/) directory is for long-form documentation
  (deployment runbook, design notes); ad-hoc scratch files do not
  belong there.

### Git and GitHub language

**Always write Git and GitHub content in English** — commit messages,
branch names, tag names and messages, PR titles and bodies, PR review
comments, issue titles and bodies, issue comments, Discussions posts,
release notes. This applies regardless of the language a contributor or
reporter writes in: translate substance into English before committing
or posting. The only exception is verbatim quoting of existing
non-English content (e.g. quoting a user-reported error message in an
issue) — the surrounding prose you author stays English.

Reason: the codebase has international contributors and the source-of-
truth audit trail (git log, PR history, advisories) must be readable by
all of them.

---

## Architectural invariants to know before you change code

The codebase has a small number of invariants that exist because real
bugs hit production when they were violated. They are enforced by
ArchUnit, Checkstyle, the CI build, and — where automation cannot reach
— by review. Read the matching AGENTS.md / README.md sections **before**
you touch these areas.

### Security model

- All three apps use Spring Security with Keycloak OIDC. Backend and
  ingest = resource servers (validate JWTs); frontend = OAuth2 client.
  Member data requires authentication. The anonymous landing, legal and infrastructure
  routes are enumerated in [REQ-SEC-037 and REQ-SEC-052](docs/specs/security-and-access.md).
  The Exchange gateway also publishes its [contract and schemas](docs/exchange/README.md).
- Every backend REST handler has a method- or class-level `@PreAuthorize`. Enforce
  object and field access in the domain's policy and projection. Controllers read the
  principal from Spring's authentication parameters, business services use
  `AuthHelperService`, and mappers use a viewer-access interface where needed.
  [`ArchitectureTest`](backend/src/test/java/de/greluc/krt/profit/basetool/backend/ArchitectureTest.java)
  guards these boundaries. Controllers return DTOs. The frontend has no Spring Data JPA dependency.
- In the frontend every handler carries a gate of its own or its class's,
  and the route table with its gates is a committed snapshot
  (`frontend/src/test/resources/security/route-gate-snapshot.txt`). An
  intended change rewrites it with
  `./gradlew :frontend:test -PupdateSnapshots`; commit the diff with the
  change so the reviewer sees it (REQ-FE-025).
- A type the frontend newly flashes or stores in the session gets an
  exact entry in `SessionTypeAllowList.SESSION_BOUND_TYPES` in the same
  change; `SessionBoundTypeClosureTest` fails the build until it has
  one, and on an entry nothing stores any more (REQ-FE-027).
- Full role / permission matrix:
  [`ROLES_AND_PERMISSIONS.md`](ROLES_AND_PERMISSIONS.md).

### Multi-user data isolation

- Resolve the authenticated member for personal data. For shared records, apply the
  domain's read and write policies, including active unit context and ownership.
- Every non-admin receives the peer projection of other members, including embedded
  users. `UserMapper.toDto` keeps the full projection for admins and the caller's own
  record. Mission endpoints returning sensitive DTOs also apply `MissionPeerRedactor`;
  `peerReadableMissionEndpointsMustRedactPii` checks the affected handlers.
  See [REQ-SEC-007](docs/specs/security-and-access.md).

### Multi-squadron tenancy

- The tenant unit is the **OrgUnit** (Staffel, Spezialkommando, and the
  Bereich / Organisationsleitung levels above them). `Ship`,
  `InventoryItem` (direct Lager-View) and `RefineryOrder` are **strictly
  scoped** by `owning_org_unit_id`, with a per-owner escape for the row's
  own owner; `Operation` is strict with two read-only escapes; `Mission`
  is visible beyond its unit unless it is internal.
- Current members of eligible Profit units and admins can read every job order. Other
  readers need a qualifying relationship to the order, such as a requesting, responsible
  or supporting unit, an assignee entry or retained unit involvement. aUEC orders also
  admit explicitly account-linked holders and recipients. Processing and requester edits
  have separate current-writer checks. Exchange, Bank, Inventory, Mission and blueprint
  producer data each retain their own access rules.
  See [REQ-ORDERS-052 and REQ-ORDERS-053](docs/specs/orders-core.md).
- Use [`AccessGateService`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/scope/api/AccessGateService.java)
  and the domain's scoped queries and policies. Where a mutation uses `MissionEditor`
  or `JobOrderEditor`, the editor checks access on the loaded aggregate (REQ-SEC-085).
- ArchUnit rule `staffelScopedServicesMustWireOwnerScopeOrAuthHelper`
  breaks the build if a staffel-scoped service stops injecting
  `AuthHelperService` or a scope-kernel service. Update the whitelist in
  [`ArchitectureTest`](backend/src/test/java/de/greluc/krt/profit/basetool/backend/ArchitectureTest.java)
  when you add a new staffel-scoped aggregate.
- Full scope model: [`docs/specs/org-unit-tenancy.md`](docs/specs/org-unit-tenancy.md) (`REQ-ORG-*`).

### Concurrency: optimistic locking and the `*WithinTransaction` pattern

The codebase has been bitten by optimistic-locking traps multiple times.
The rules in [`docs/agents/backend-concurrency.md`](docs/agents/backend-concurrency.md) exist
because of real bugs that shipped. The short version:

- **Optimistic locking.** Every edit based on a snapshot echoes the observed entity
  or section version. A stale write returns HTTP 409. The
  [concurrency rules](docs/agents/backend-concurrency.md) cover explicitly
  last-writer-wins operations such as the payout-status toggle.
- **`@Modifying` bulk updates with `clearAutomatically = true` detach
  the entire persistence context.** Never run such a bulk update inside
  a loop that mutates more than one item of the same aggregate.
- **`*WithinTransaction` pattern** — when a `@Transactional` service
  method modifies an entity and then calls another service that operates
  on the **same** entity, expose a dedicated
  `completeSomethingWithinTransaction(Entity entity)` method annotated
  `@Transactional(propagation = MANDATORY)` that operates on the
  already-managed entity and relies on dirty-checking. Canonical
  example:
  [`JobOrderService.completeJobOrderWithinTransaction`](backend/src/main/java/de/greluc/krt/profit/basetool/backend/joborder/internal/JobOrderService.java).
- **Pessimistic locking** for bulk reorders / priority shifts:
  `@Lock(LockModeType.PESSIMISTIC_WRITE)` (or atomic SQL).

### API conventions

- Versioned URI paths `/api/v1/...`; a breaking change is a hard cut
  (ADR-0234): the operation moves or changes in place, in one release
  with the frontend that calls it. The exchange relay operations and
  `POST /internal/discord/account-existence` stay frozen (REQ-API-001).
- **DTOs only at boundaries.** Never expose JPA entities. DTOs are
  records with Jakarta validation annotations on write fields.
- `@Valid` on every `@RequestBody` for POST / PUT / PATCH.
- Errors are RFC 7807 Problem Details (`application/problem+json`) via
  `GlobalExceptionHandler` — do not throw into the void.
- List endpoints take `Pageable` and return `PageResponse`. **Whitelist
  allowed sort fields** in the service — never pass user input directly
  to `Sort`.
- All timestamps in UTC (`Instant` / `OffsetDateTime`); timezone
  conversion happens in the display layer only.
- Keep [`backend/src/main/resources/api/openapi.json`](backend/src/main/resources/api/openapi.json)
  in sync with controller changes; every endpoint carries SpringDoc
  annotations (`@Operation`, `@ApiResponses`).

### Database

- Schema is owned by Flyway. Every change is a new
  `V<n>__<description>.sql` under
  [`backend/src/main/resources/db/migration`](backend/src/main/resources/db/migration).
- **Hibernate `ddl-auto` stays at `validate` everywhere — never
  `update` or `create`.** Validate is one-directional (entity → DB);
  orphan DB columns are intentional during two-phase drops.
- Destructive operations follow the two-phase rule (stop-write release
  → drop release) documented in
  [`db/migration/README.md`](backend/src/main/resources/db/migration/README.md).
- Avoid N+1: prefer `JOIN FETCH`, `@EntityGraph`, or Spring Data
  projections.

### Frontend resilience and config

- WebClient is centrally configured (base URL, headers, connect / read /
  write timeouts).
- **Resilience4j** wraps every backend call (Timeout, Retry,
  CircuitBreaker, Bulkhead). State transitions are logged via
  `ResilienceEventLogger` so degraded-backend symptoms
  (`SERVICE_UNAVAILABLE`, `BACKEND_TIMEOUT`) always have a matching log
  line.
- Type-safe configuration via `@ConfigurationProperties` + `@Validated`
  on every Keycloak / backend / limits properties class. Misconfiguration
  is caught at startup.

### Logging

- All three apps emit one access-log line per request and enrich every
  log line with MDC fields `correlationId` and `userId`; backend and
  frontend add `orgUnitId`. Details:
  [`docs/specs/observability.md`](docs/specs/observability.md).
- The `prod` profile additionally writes structured JSON
  (`LogstashEncoder`) to `logs/{backend,frontend,ingest}.json`, which
  Alloy ships to Loki; errors also roll into `*-error.log`.
- **Never log names, emails, JWTs, or tokens.**

### Tests

- Tests live in the same package structure under `src/test/java/`
  mirroring `src/main/java/`.
- Naming: `*Test` suffix (`UserServiceTest`).
- Structure: Given / When / Then (or Arrange / Act / Assert).
- Mock external / complex dependencies with Mockito (`@Mock`,
  `@InjectMocks`).
- Test-only configuration — the `test` profile's `application-test.yml`
  included — lives in `src/test/resources`, never in `src/main/resources`;
  the `jar` / `bootJar` tasks fail when a shipped jar contains one.
- A Testcontainers image a test starts must be the one production runs:
  Redis comes from `TestImages.REDIS` and PostgreSQL from `TestImages.POSTGRES`
  in `test-support`, which a guard test keeps equal to the compose file and the
  Quadlet units. The backend's `jdbc:tc:postgresql:19-alpine` URL cannot carry
  a digest, so the backend's test `PinnedPostgresImageSubstitutor` (activated
  in its test `testcontainers.properties`) swaps in the pinned reference. A Dependabot
  digest bump of either image updates the constant in the same PR.
- **Every new feature ships with tests.** No exceptions.
- **Never use production / real credentials in tests or local test
  stacks.** This is a hard rule covering Mockito unit tests, MockMvc,
  `@SpringBootTest`, TestContainers, and any locally-spun-up stack used
  to verify a change. The recovery for a leaked secret is more
  expensive than always using the `.env.test` / throwaway `keystore.p12` /
  stripped `realm-export.json` route described in
  [README → Running the local test stack](README.md#running-the-local-test-stack) and
  [`docs/agents/testing.md`](docs/agents/testing.md).

---

## Before-you-push checklist

A condensed version of the PR template. Run through this before opening
the PR — every box should be reasonably tickable.

- [ ] `./gradlew spotlessApply` was the last formatting change.
- [ ] `./gradlew check` passes locally (Spotless, Checkstyle, SpotBugs, the frontend asset linters and type check, tests).
- [ ] No new Checkstyle / SpotBugs findings in the **changed code**.
- [ ] Every new / changed public API has Javadoc — concrete, code-specific, no boilerplate.
- [ ] New / changed code has tests (`*Test`, Given/When/Then); concurrency-sensitive changes test the optimistic-lock path.
- [ ] No production credentials in test artefacts, stack spin-ups, or screenshots.
- [ ] For user-visible changes, a changelog fragment `changelog.d/<name>.md` added in the correct category (`Added` / `Changed` / `Deprecated` / `Removed` / `Fixed` / `Security`), `CHANGELOG.md` itself untouched — entries are written in German, short and user-facing, like the existing ones ([`changelog.d/README.md`](changelog.d/README.md)).
- [ ] No tokens, passwords, real names, emails, or JWTs in the diff or in logs.
- [ ] My [CLA](CLA.md) is on file (one-time, signature in [`docs/cla-signatures.md`](docs/cla-signatures.md) or via CLA-Assistant).
- [ ] **Every** commit in the PR carries a `Signed-off-by:` trailer (DCO; `git commit -s`).
- [ ] For schema changes: a new `V<n>__<desc>.sql` migration, `ddl-auto=validate` still passes, destructive operations follow the two-phase rule.
- [ ] For API changes: `openapi.json` updated, every endpoint carries SpringDoc annotations, write DTOs carry Jakarta validation annotations, list endpoints whitelist sort fields, all timestamps in UTC.
- [ ] For UI changes: verified on at least one of each device class (Smartphone / Tablet / Desktop / Ultra-wide), every user-visible string in `messages_de.properties` and `messages_en.properties`, umlauts encoded `\uXXXX` in `.properties`, literal in Markdown.
- [ ] For dependency upgrades: edited the version catalog `gradle/libs.versions.toml`, not `build.gradle.kts` directly (there is no `versions.properties`; the refreshVersions run recreates an empty, gitignored one), and regenerated `gradle/verification-metadata.xml` ([Dependency verification](#dependency-verification)).
- [ ] For build-script changes: `./gradlew help --configuration-cache` twice (second run reuses the entry) and `./gradlew build -m --configuration-cache` are green.

If you find yourself wanting to skip a checklist item "for now", that is
the moment to add a follow-up issue and link it from the PR description
instead of silently shipping the gap.

---

## License

Profit Basetool is released under the
[GNU General Public License v3.0](LICENSE.md). By contributing, you
agree that your contribution is distributed under GPL-3.0.

Two contributor agreements complement the GPL-3.0 license and are
covered in their own sections above:

- The one-time [Contributor License Agreement](#contributor-license-agreement-cla) — defines the IP terms under which the Project may use Your contributions in perpetuity. Full text in [`CLA.md`](CLA.md).
- The per-commit [Developer Certificate of Origin sign-off](#developer-certificate-of-origin-dco-sign-off) — certifies that this specific commit is Your own work (or third-party work You are allowed to forward).

If You incorporate third-party code, make sure the upstream license is
compatible with GPL-3.0 and disclose it in the PR description
(see [§ 6 of the CLA](CLA.md#6-third-party-material)). Common
GPL-compatible upstream licenses include MIT, BSD-2/3-Clause, Apache
2.0 (with caveats), and ISC; LGPL and AGPL are compatible in
context-sensitive ways. When in doubt, ask in the PR or via
[lucas.greuloch@gmail.com](mailto:lucas.greuloch@gmail.com) before submitting.

---

Thanks again for being here. The Profit Basetool exists because a
bunch of people kept showing up to make squadron logistics a little
less painful — your contribution is part of that.
