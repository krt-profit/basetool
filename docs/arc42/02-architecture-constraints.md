# 2. Architecture constraints

Constraints are the things the architecture had to accept rather than choose. They are listed here
so a later reader does not mistake a constraint for a preference and "improve" it.

## 2.1 Organisational and legal

| Constraint | Consequence for the architecture |
| --- | --- |
| **One maintainer, one production deployment.** There is no ops team. The only other environment is a testing host that serves no users and is fed by its own `:testing` promotion channel (`REQ-OPS-022`). | Every operational action has to be a runbook, a script or the Ansible role, not tribal knowledge. Delivery is a timer pulling a signed bundle rather than a pipeline somebody drives. |
| **Unofficial, non-commercial *Star Citizen* fan project.** Not affiliated with or endorsed by Cloud Imperium. | Game data may be used within the fan-content terms; the tool can never present itself as official. Asset provenance is tracked (`docs/images/fankit/`). |
| **GPL-3.0-only**, with a DCO sign-off on every commit. | Third-party code has to be licence-compatible, and that is gated: every shipped module runs Licensee against a GPL-3.0-compatible allow-list in `check`, and `/licenses` lists what ships (ADR-0197). SBOMs are produced per module (CycloneDX) and dependency CVEs gate the build. |
| **GDPR: the maintainer is the controller** for real members' personal data. | Export and erasure are product features, not manual database work — including the free-text surfaces no foreign key points at. Retention is bounded and specified rather than open-ended. |
| **German is the primary language of the users.** | German is the default locale, English the second. Every user-visible string comes from the message bundles; there is no hardcoded UI text anywhere. |

## 2.2 Technical

| Constraint | Detail |
| --- | --- |
| **Java 27, Spring Boot 4.2** | The current Java feature release, moved on within its support window until Java 29 (LTS) (ADR-0398); Boot 4 sets the servlet, security and observability idioms the modules follow. Only final language and library features: no `--enable-preview`, no incubator modules, no `import module` (ADR-0223). |
| **PostgreSQL 19 for the backend and 18 for Keycloak**, backend schema owned by **Flyway** | Hibernate runs `ddl-auto=validate` everywhere. Nothing but a migration changes the schema — including in tests. |
| **Keycloak 26** as the only identity provider | Keycloak authenticates the member. The backend derives authorities from `user_roles` and org-unit memberships. Admin authority also requires evidence of the second factor in the token (REQ-SEC-082, REQ-SEC-088). |
| **Redis** as the session store | Sessions must survive a frontend restart and be shared across replicas. The frontend alone uses `redis-session` for Spring Session, order money drafts and opened confirmations. `redis-shared` carries cross-service data and live-sync pub/sub (ADR-0388). |
| **Gradle 9, Kotlin DSL, version catalog** | Versions live in `gradle/libs.versions.toml` and nowhere else; repositories only in `settings.gradle.kts`. CI builds with the configuration cache, so the build scripts must stay compatible with it. There is no `versions.properties`; the refreshVersions plugin applies only under `-PrefreshVersions`. |
| **Rootless Podman 6 with Quadlet units** on Rocky Linux 10.3, SELinux enforcing | The production runtime since 2026-09-22 (ADR-0163). Containers are systemd units owned by an unprivileged service user; there is no Docker socket to hand anything. The Compose files remain the *source* the units are generated from, and the local and test stacks still run on Compose. See §7. |
| **Every resolved build dependency matches a committed checksum** | `gradle/verification-metadata.xml` pins each jar, POM and module file by SHA-256 and Gradle refuses anything else, whichever repository served it (ADR-0208, REQ-OPS-034). That is what lets the build read Maven Central through Google's mirror first (ADR-0401). A change to the dependency graph carries the regenerated file. |
| **Images are pinned by digest, Cosign-signed, and verified before they run** | A tag is not an identity. The deploy refuses an image whose signature does not verify against the pinned workflow identity. |
| **Node 26 for the frontend's asset toolchain** | It is a build-time dependency only; nothing in the served application is a Node runtime. |

## 2.3 Conventions that function as constraints

These are written down in `AGENTS.md` and enforced by gates, which makes them binding in practice
even though they are style rules on paper:

- **Constructor injection only** (no `@Autowired` field, REQ-SEC-003), Lombok maximised, records for DTOs, JetBrains nullity annotations
  where the code establishes a contract (ADR-0192).
- **One logging facade, enforced** — `@Slf4j` everywhere but `keycloak-spi`, where it is
  `@JBossLog`; every other logging annotation is a compile error, and a hand-written logger or a
  console write in `src/main` fails a CI job (ADR-0193).
- **Javadoc is mandatory and gate-enforced** on every type and public member. Checkstyle enforces
  the form; the substance is on the author. A misplaced or orphaned Javadoc fails the build in
  every source set, `test` and `e2e` included (ADR-0222).
- **Javadoc and short technical comments, no history** (ADR-0214). Both are short and describe the
  current state; reasoning goes into the commit message and the PR, durable facts into the spec,
  the ADR or the runbook.
  Nothing gates this beyond review.
- **Google Java Style**, applied by Spotless and checked by Checkstyle; SpotBugs runs on `main`.
  The backend's `compileJava` runs Error Prone, whose NullAway and chosen checks fail the build,
  and with `-Werror` every other javac or Error Prone warning fails it too
  ([ADR-0237](../adr/0237-error-prone-and-nullaway-check-the-nullness-annotations-at-compile-time.md),
  [ADR-0444](../adr/0444-chosen-error-prone-checks-fail-the-build.md)).
- **One format for every file a formatter owns.** `./gradlew spotlessApply` runs google-java-format,
  ktfmt, Gson, Ruff, shfmt and Prettier; `check` and a versioned `pre-push` hook refuse anything
  else, whichever person or agent wrote it (REQ-OPS-058, ADR-0390).
- **The repository is public, so it names no private infrastructure.** Addresses come from the
  documentation ranges, hosts are named by role, and no profile path, workstation name, real SSH key
  or private share link is written down; gitleaks reports these shapes before every push and in
  every pull request, and a clone's own denylist runs beside them in the `pre-push` hook
  (REQ-SEC-094, ADR-0441).
- **Files and methods do not grow.** Checkstyle caps a production file at 1,000 lines and a method at
  150; the larger ones are allow-listed at their current size, and an entry only goes down
  (REQ-OPS-048, ADR-0267).
- **Every user-visible string is translated**, and German umlauts are `\uXXXX`-escaped inside
  `.properties` and literal UTF-8 everywhere else.
- **English for all developer-facing prose** — commits, PRs, issues, Javadoc. The German
  end-user wiki is the single deliberate exception.

## 2.4 The documentation constraint

`AGENTS.md` binds every change to update the specs, the ADRs, the README, the role matrix and the
German wiki in the same unit of work. Nothing in CI can enforce the wiki half — it is a separate
git repository — which is why the rule is written into every place an agent or a contributor starts. It is a constraint on how work is done,
not a suggestion about tidiness.
