<!--
Thanks for the PR. Please fill in the required sections below and work
through the checklist as far as it applies. Sections marked "(if affected)"
are optional — the reviewer will check them against the code.

If this is a draft PR: mark it as Draft and prefix the title with "WIP".
-->

## What's this about?

<!--
1-3 sentences: what does this PR change and WHY (not WHAT — the diff shows
that). Link related issues (e.g. `closes #123`, `refs #456`).
-->

## Type of Change

- [ ] Bug fix (non-breaking, fixes a specific problem)
- [ ] Feature (non-breaking, adds functionality)
- [ ] Breaking change (describe the affected consumers and rollout under REQ-API-001)
- [ ] Refactor / tech debt (no user-visible change)
- [ ] Documentation
- [ ] Build / CI / Dependencies
- [ ] Test coverage / test infrastructure

## Affected Modules

- [ ] `backend`
- [ ] `frontend`
- [ ] `ingest`
- [ ] `logging-support` / `technical-support` / `tls-support` / `test-support`
- [ ] `keycloak-spi` / `keycloak-theme`
- [ ] Deployment (Compose / generated Quadlet units / `ansible/` / edge / `monitoring/`)
- [ ] Other (build / docs / workflows)

## How was this tested?

<!--
Be concrete: what was verified? Which profiles, which stack variant
(Gradle bootRun, dev Compose, test stack with `.env.test`)? For UI changes:
which device classes (Smartphone / Tablet / Desktop / Ultra-wide) and
which browsers? If UI tests were not possible, say so EXPLICITLY —
don't use "tests pass" as a stand-in.
-->
-

## Checklist

### General

- [ ] PR title follows Conventional Commits (`feat(...)`, `fix(...)`, `chore(...)`, `docs(...)`, `refactor(...)`, `test(...)`).
- [ ] Branch is up to date with `main` (rebased or merged, no stale diff).
- [ ] Every user-visible change has a `changelog.d/<name>.md` fragment (correct category: Added / Changed / Deprecated / Removed / Fixed / Security); `CHANGELOG.md` itself is not edited.
- [ ] Related issues are linked (`closes #...`, `refs #...`).
- [ ] No real secrets, tokens, passwords, keystores, or personal data in the diff.
- [ ] I have signed the [Contributor License Agreement](../CLA.md) (one-time; see [`docs/cla-signatures.md`](../docs/cla-signatures.md) or the CLA-Assistant flow).
- [ ] **Every** commit in this PR carries a `Signed-off-by:` trailer (DCO via `git commit -s`; see [CONTRIBUTING.md](../CONTRIBUTING.md#developer-certificate-of-origin-dco-sign-off)).

### Code Quality

- [ ] `./gradlew spotlessApply` was run, and `./gradlew check` passes locally (Spotless, Checkstyle, SpotBugs, the frontend asset linters and type check, tests).
- [ ] All Checkstyle and SpotBugs findings in the **changed code** are fixed — no new warnings on top.
- [ ] No `@SuppressWarnings` / `@SuppressFBWarnings` / Checkstyle suppressions without a justification for this specific call site — in `@SuppressFBWarnings(justification = "...")` where available, otherwise in the commit message and this PR, never in a code comment.
- [ ] Comments are Javadoc or short technical comments of the current state, no history or TODOs; the reasoning is in the commit messages and this PR (ADR-0214).
- [ ] Constructor injection via Lombok `@RequiredArgsConstructor`, no field `@Autowired`.
- [ ] Loggers exclusively via `@Slf4j` (`@JBossLog` in `keycloak-spi`), not instantiated manually.
- [ ] Records for DTOs and immutable config wrappers, no POJO boilerplate.
- [ ] Javadoc on every new/changed class, interface, enum, record, and public/protected method — concrete and code-specific, no generic "Returns the value".

### Tests

- [ ] New features / fixes have tests (naming: `*Test`, Given/When/Then structure).
- [ ] Tests run through the Gradle wrapper using the relevant test task.
- [ ] For concurrency/locking changes: optimistic-lock paths tested, `*WithinTransaction` pattern respected (see [`docs/agents/backend-concurrency.md`](../docs/agents/backend-concurrency.md)).
- [ ] No production credentials in tests or in locally spun-up test stacks (use `.env.test` + throwaway keystore + stripped realm).

### API & Database (if affected)

- [ ] Internal frontend/backend API changes ship together under `/api/v1/...`. Changes preserve the Exchange and Keycloak SPI contracts (REQ-API-001).
- [ ] Every new/changed backend REST endpoint has a method- or class-level `@PreAuthorize` and complete SpringDoc annotations (`@Operation` with summary/description, `@ApiResponses` with domain descriptions per status code).
- [ ] DTOs (records) at the controller boundary, MapStruct mapper for Entity<->DTO — **no JPA entities** in the response.
- [ ] `@Valid` on every `@RequestBody` (POST/PUT/PATCH); write DTOs carry Jakarta validation annotations.
- [ ] List endpoints accept `Pageable` and return `PageResponse`; sort fields are limited via a **whitelist** in the service (no user input passed directly into `Sort`).
- [ ] Timestamps as `Instant` / `OffsetDateTime` in UTC; timezone conversion happens exclusively in the display layer.
- [ ] Affected contracts are current. For backend changes, check the generated OpenAPI and relay documents. For public Exchange changes, update the gateway contract, schemas and [client documentation](../docs/exchange/README.md).
- [ ] New DB changes are provided as a `V<n>__<desc>.sql` Flyway migration; `ddl-auto` stays `validate`.
- [ ] Destructive DB operations follow the two-phase pattern from `backend/src/main/resources/db/migration/README.md`.

### Security & Data Isolation (if affected)

- [ ] Personal records and shared unit data follow the domain's read and write policies, including active context, owner access and authorized cross-unit reads.
- [ ] Every non-admin sees the peer projection of other members. Mission handlers redact sensitive DTOs as required by [REQ-SEC-007](../docs/specs/security-and-access.md).
- [ ] Backend controllers, business services and mappers obtain viewer identity through the project's [access boundaries](../CONTRIBUTING.md#security-model).
- [ ] Frontend does not depend on Spring Data JPA and does not access the DB or Keycloak Admin API directly (ArchUnit rule).
- [ ] No tokens, emails, or real names in logs.
- [ ] Every new or changed mutation in an audited area records its audit event (REQ-AUDIT-001, [`docs/specs/audit.md`](../docs/specs/audit.md)).

### UI / Frontend (if affected)

- [ ] Layout works across phone, tablet (both orientations), desktop and wide screens. Check touch targets and reference viewports against [REQ-UI-009](../docs/specs/ui-design-system.md#req-ui-009--responsive-across-four-device-classes).
- [ ] Styleguide respected (brand orange `#E77E23`, `Lato`-only type — headlines = Lato Bold + uppercase, department colors semantically correct).
- [ ] No `confirm()` / `alert()` / native browser dialogs — KRT modals/toasts instead.
- [ ] User-visible application strings have German and English message keys. The build generates the frontend fallback from `messages_de.properties`; umlauts in `.properties` as `\uXXXX`, in Markdown literal UTF-8.
- [ ] Mutations update the DOM in place via `krtFetch` — no full-page reload on success — and shared surfaces propagate a peer's change (REQ-FE-001…010).
- [ ] DOM `data-version` attributes are consistently propagated after AJAX updates to **all** related elements (edit buttons, modals, action buttons in the same `<tr>`/container) — otherwise 409 on the next click.
- [ ] Resilience4j paths considered for new backend calls (Timeout / Retry / CircuitBreaker / Bulkhead).

### Documentation (if affected)

- [ ] Specs (`docs/specs/`, `REQ-<AREA>-NNN`) and, for a design decision, an ADR (`docs/adr/`) move with the change.
- [ ] `README.md`, [`ROLES_AND_PERMISSIONS.md`](../ROLES_AND_PERMISSIONS.md), the arc42 chapters (`docs/arc42/`) and the German user wiki are updated where the change affects them.
- [ ] Monitoring (metrics, alert rules, dashboards, probes under `monitoring/`) is adjusted for new or changed jobs, endpoints and integrations (REQ-OBS-005…011).

### Configuration & Dependencies (if affected)

- [ ] Dependency updates exclusively in the version catalog `gradle/libs.versions.toml` (not directly in `build.gradle.kts`).
- [ ] New env vars / properties are documented (`.env.example`, `README.md`, `application-*.yml`, `@ConfigurationProperties` with `@Validated`).
- [ ] A change to a `docker-compose*.yml` service regenerates the Quadlet units (`python3 scripts/generate-quadlet.py`; CI checks with `--check`).
- [ ] Refresh-Versions / Dependabot reviewers do not have competing open PRs on the same configuration area.

## Migration and Deployment Notes

<!--
If this PR needs special attention on deploy, note it here:
- new required env var
- rollout ordering (e.g. Flyway step 1 before backend deploy, step 2 after frontend deploy)
- cache to invalidate / Redis keys to delete
- manual steps for admins (Keycloak realm, UEX API key, ...)
- backwards-compat window and sunset date

If there is nothing to consider: "None."
-->

## Screenshots / Demos (optional)

<!-- For UI changes: before/after, ideally per device class. -->

## Reviewer Notes

<!--
What should the reviewer pay particular attention to? Which parts are
subtle? Where were trade-offs made deliberately? What is explicitly NOT
part of this PR and comes later (with a link to the follow-up issue)?
-->
