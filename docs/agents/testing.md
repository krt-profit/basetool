# Testing rules

The full test rules, above all the credential rule for tests and local stacks.

- **Every new feature ships with tests.** No exceptions.
- **A test waits for a condition, never for a fixed time** (REQ-OPS-072). Use Awaitility:
  `await("<what>").atMost(<bound>).until(<condition>)`, with `pollDelay(Duration.ZERO)` when the
  condition may already hold; for "nothing happens", `during(<window>)` with a slightly longer
  `atMost`. Redis subscriptions are live once `RedisSubscriptions.awaitLive` (test-support)
  returns. `Thread.sleep`, `TimeUnit.*.sleep` and `LockSupport.park*` fail `repo-lint.yml`
  (`scripts/check-test-sleeps.py`) unless the wait itself is the behaviour under test — a stub that
  answers after a client timeout, an idle connection, a retry backoff — and its file is listed in
  `config/test-sleeps.txt` with the count and the reason. The list only shrinks.
- **An E2E test whose second page is to follow a change waits for that page's live-sync room before
  it makes the change**: `E2eSupport.awaitRooms(page, "<topic>")`, or `awaitRoomOf(part)` for a
  part with `data-live-sync-topic`. Name the room; that some room is joined says nothing about it.
- **The build names every Node test** (REQ-OPS-076). A new `frontend/scripts/*.test.mjs` gets its
  `registerNodeScriptTest` in `frontend/build.gradle.kts`, with the files it reads as inputs, and its
  task joins the list `check` depends on; `scripts/check-node-tests.py` fails `repo-lint.yml` otherwise.
- **No test class keeps the production class graph in a static field.** Read it through
  `ModuleSubjects.importBackendMainClasses()` in the test or in an instance field: with its rules
  evaluated the graph takes about 400 MB, which the Spring contexts of the same JVM need. After
  `ApplicationModules.of` or `new Documenter(Class)`, call `ModulithGraphs.release()` in an
  `@AfterAll`. A class that imports planted fixtures itself goes onto the list of
  `ProductionGraphReleaseTest`, which checks this. The guard sees a static field written in the
  method that takes the graph, and a static method that takes it and returns an ArchUnit type; any
  other way to a static field is not seen.
- **Use only throwaway credentials for tests and local verification stacks**, including unit tests,
  integration tests and manually started stacks. Keep production and shared credentials out of
  worktrees, logs, volumes, screenshots and backups. This covers database, SMTP, Keycloak and OIDC
  passwords, signing keys, production `.env` files, keystores and realm exports.
- The [managed preview](ui-preview.md) supplies a synthetic realm and matching credentials.
  For [manual Compose verification](../../README.md#running-the-local-test-stack), use
  `--env-file .env.test`, a synthetic realm and `docker-compose.test.yml`. Remove the disposable
  project's volumes with `down --volumes` when finished.
- The test override mounts the committed [test TLS material](../../docker/test-tls/README.md)
  by fixed paths. Its published leaves cover local names and its CA signing key was destroyed
  ([ADR-0139](../adr/0139-shared-committed-tls-material-for-the-test-stack.md)).

## A fix ships with a test that fails without it

A regression test that passes with and without the fix proves nothing (REQ-OPS-073,
[ADR-0445](../adr/0445-a-fix-is-checked-against-the-code-before-the-fix.md)).

- **Write the test first and watch it fail** on the unfixed code, then fix.
- **Test the observable behaviour through the existing API.** A test that calls a helper the fix
  adds does not compile on the code before the fix and is inconclusive.
- **Prefer a unit test.** `fail-before.yml` runs a fix's added or changed `*Test` classes at the
  head and on the code before the fix — every file the pull request changed outside the test
  source sets reset to the merge base — and warns when all of them pass there. A class that starts
  a Spring Boot context or a container is listed, not run.
- **A fix** is a pull request titled `fix(...)` or one that adds a `### Fixed` changelog fragment.
- Locally: `python3 scripts/ci-fail-before.py --base origin/main --head HEAD --title "fix: …"`
  (`--include-context` also runs the context tests; `--scratch <dir>` places the two scratch
  worktrees in your task directory).

## Which E2E tests run on every engine

A pull request runs the whole E2E suite on Chromium and only the tests tagged
`@Tag("browser-sensitive")` on Firefox and WebKit; the nightly run covers everything on all three
(ADR-0498). Add the tag, as a literal beside `@Tag("e2e")` or on a single method, when the result
depends on the engine:

- measured geometry, scrolling, sticky or fixed elements, the layout per device class;
- touch, pointer, drag, focus and keyboard;
- cookies, navigation, reloads and the sign-in redirect;
- native number, date and select fields, the clipboard, script loading and order.

A flow that submits forms and reads the rendered result does not need it. When the nightly run finds
an engine-specific defect in an untagged test, the fix adds the tag. The label `e2e` starts the suite,
but not on a draft.

## Managed E2E runtime artifacts

The standard Gradle E2E harness accepts test-only `E2E_REALM_PATH` for its generated synthetic
realm and passes that absolute path to `docker-compose.e2e.yml`. The default remains
`<repoRoot>/realm-export.json`. Set the path inside the agent's task directory when local
scratch-file rules require it. The ignored `frontend/build/e2e` runtime/auth/log directory may
point into the same directory; ordinary Gradle outputs keep their standard locations. Production
Compose and the committed throwaway TLS files are unaffected.

The harness disables implicit Compose `.env` loading. Set `E2E_ENV_PATH` to a synthetic
`.env.test` file inside the task directory to pass it explicitly with `--env-file`; the
harness supplies its throwaway service credentials through the subprocess environment.
