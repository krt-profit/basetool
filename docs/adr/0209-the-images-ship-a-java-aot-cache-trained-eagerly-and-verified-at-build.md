# ADR-0209 — The images ship a Java AOT cache, trained on an eager context refresh and verified at build time

- **Status:** Accepted — amended 2026-09-23 (Amendment 1: the training run unsets the release builder's `OTEL_*` variables and stores no machine code), 2026-10-31 (Amendment 2: the machine-code check refuses every code-cache report but the empty one) and 2026-12-01 (Amendment 3: JDK 27's class-linking cache drops the built-in loaders' parallel-capable registration; the cache keeps class linking)
- **Date:** 2026-09-23
- **Deciders:** @greluc (IMG-MOD-11, IMG-PERF-12, IMG-CI-13 and IMG-SIMP-14 approved with the
  improvement audit of 2026-09-22; "adopt the AOT cache only if readiness is not worse")
- **Amends:** [ADR-0180](0180-compact-object-headers-on-java-25.md) — its object-layout invariant now
  binds an AOT cache instead of an AppCDS archive, and a mismatch is detected instead of silent
- **Related:** `REQ-OPS-030`, `REQ-OPS-031`
  ([`deployment-delivery.md`](../specs/deployment-delivery.md)) · `REQ-OBS-007`
  ([`observability.md`](../specs/observability.md)) · `docker/app/Dockerfile` ·
  `monitoring/loki/rules/fake/basetool-log-alerts.yml` (`JvmStartupCacheRejected`) ·
  `scripts/check-object-layout-parity.py` · `scripts/check-loki-rule-signatures.py`

## Context

Since the Alpine images, every app image baked a **dynamic AppCDS archive**: a training run in the
runtime stage (`-XX:ArchiveClassesAtExit=/app/application.jsa -Dspring.context.exit=onRefresh
-Dspring.main.lazy-initialization=true …`), `|| true` behind it, and an entrypoint
`sh -c 'if [ -f /app/application.jsa ]; then exec java -XX:SharedArchiveFile=… ; else exec java …; fi'`.
ADR-0180 added the one invariant this depends on — the object layout of the training run and of
the runtime must agree — and recorded that a mismatch is silent: the JVM refuses the archive and
starts without it.

The improvement audit of 2026-09-22 asked three questions about that design. Reproducing the
training runs on 2026-09-23 answered them, and the answers were worse than the questions:

1. **The backend and frontend training runs did not complete — and never had.** Both died at
   `Could not load store from 'classpath:keystore.p12'`: `server.ssl` is on in every profile and the
   keystore is mounted at run time, never baked. The context aborted while the web server was being
   created, and `ArchiveClassesAtExit` dumped whatever the JVM had loaded until then. Only the ingest
   run, which already passed `-Dserver.ssl.enabled=false`, trained on a refreshed context. Nothing
   noticed, because the `|| true` and the `if [ -f … ]` fallback were built precisely so that nothing
   would (IMG-CI-13).
2. **Lazy initialisation hid most of the application from training** (IMG-PERF-12). Under
   `lazy-initialization` a refresh instantiates only what the web server and its filters need.
3. **Nothing checked that a produced archive would be accepted** — the ADR-0180 mismatch, or any
   other reason the JVM refuses a cache (IMG-CI-13).

Java 25 offers a successor to dynamic AppCDS, the **AOT cache** (JEP 483, with JEP 514's one-step
`-XX:AOTCacheOutput` and JEP 515's method profiles): the training run records the classes it loaded
*and linked*, plus profiling data, and the runtime maps them with `-XX:AOTCache` (IMG-MOD-11). It
brings a switch the AppCDS path never had: `-XX:AOTMode=on` makes a JVM that cannot use the cache
refuse to start, instead of warning and carrying on.

## Decision

1. **The images ship a Java AOT cache**, `/app/app.aot`, created in the runtime stage of
   `docker/app/Dockerfile` by `java -XX:AOTCacheOutput=/app/app.aot -XX:+UseCompactObjectHeaders
   -Dspring.context.exit=onRefresh …`, and loaded by an **exec-form** entrypoint,
   `["java", "-XX:AOTCache=/app/app.aot", "-jar", "/app/app.jar"]`. No shell sits between the
   container runtime and the JVM any more.
2. **The training run refreshes the whole context — no lazy initialisation.** Each module replaces
   exactly the external service it cannot reach in a build container, and nothing else:
   - all three: `server.ssl.enabled=false`;
   - backend: a JDBC URL on the reserved, never-resolving `aot-training.invalid`, Hikari's
     `initialization-fail-timeout=-1`, Flyway off, `ddl-auto=none`, Hibernate given its dialect and
     `hibernate.boot.allow_jdbc_metadata_access=false`, and a JWK set URI instead of the issuer (a
     decoder built from a JWK set URI fetches lazily, one built from an issuer at creation);
   - frontend: the `keycloak` registration pointed at a stub provider with explicit endpoints
     while `provider.keycloak.issuer-uri` stays set for the two beans that read it by `@Value`, a
     backend URL, a never-resolving Redis host, and `app.session.configure-keyspace-notifications=false`
     — a new property, default `true`, that returns Spring Session's `NO_OP` action instead of the
     startup `CONFIG GET`, the one call of the refresh that dials Redis (`RedisSessionConfig`);
   - ingest: a JWK set URI instead of the issuer.
   It trains the **default** profile, as before. The `prod` profile's startup guards
   (`JwtAudienceStartupCheck` and others) refuse a configuration without real audiences, and
   stubbing each of them would train a context no deployment runs either.
3. **Nothing about the cache is best-effort.** The image build fails when the training run does not
   complete the refresh (its log is printed with the reason), when no cache is written, or when a
   second start under `-XX:AOTMode=on` with the image's object layout refuses the cache. A bean that
   starts needing a live service at refresh time therefore breaks the image build with a message
   that says so, and gets a stub. A backend test, `ContextRefreshWithoutServicesTest`, does the same
   refresh with the options it reads from the Dockerfile, so such a bean already fails the tests.
4. **The layout is checked where it can break, three times:** before merge,
   `scripts/check-object-layout-parity.py` (in `repo-lint.yml`) compares the Dockerfile's `layout=`
   with every `JAVA_TOOL_OPTIONS` in the compose files and `quadlet/env.d`; at build time, decision 3;
   at run time, the Loki rule **`JvmStartupCacheRejected`** (warning) fires on the JVM's
   `Unable to use AOT cache` / `Loading static archive failed` lines in the `<svc>-stdout` streams —
   which is what the ADR-0180 rollback lever `BASETOOL_EXTRA_JAVA_OPTS=-XX:-UseCompactObjectHeaders`
   produces on purpose. `scripts/check-loki-rule-signatures.py` holds the rule to the verbatim lines.
5. The garbage collector is **not** part of the invariant: a cache trained under G1 is accepted by
   the ingest's Serial collector (verified), so the training run names no collector.

## Measurements (2026-09-23, Docker Desktop, 32 cores, the isolated E2E stack's throwaway credentials)

Time-to-readiness is measured from `docker compose up -d --no-deps <svc>-dev` until
`/actuator/health/readiness` answers 200 (polled every 200 ms); "Started" is Spring Boot's own
`Started … in N seconds`. Five alternating runs per variant after one discarded warm-up (the
backend's first start runs every Flyway migration); the median is reported. *AppCDS* is the image as
it shipped until this change (lazy, and for backend and frontend the half-trained archive described
above); *AOT* is this decision.

| Image    | Readiness, AppCDS | Readiness, AOT | Change | `Started … in`, AppCDS | `Started … in`, AOT |
|----------|------------------:|---------------:|-------:|-----------------------:|--------------------:|
| backend  |           14.08 s |        11.76 s |  −16 % |                12.31 s |              9.70 s |
| frontend |            7.18 s |         5.43 s |  −24 % |                 5.45 s |              3.61 s |
| ingest   |            6.16 s |         4.74 s |  −23 % |                 4.38 s |              3.06 s |

Every run of both variants reached readiness, and none printed a cache rejection. The five runs of
each cell lay within ±0.9 s of their median. Earlier, inside the image, a bare start of the ingest
context (`spring.context.exit=onRefresh`) took 6.5 s without a cache and 3.2 s with the AOT cache —
the same order as the table's gain.

**Readiness is not worse — it is better on all three**, which was the owner's condition for adopting
the AOT cache. The price is paid at build time and in bytes:

| Image    | Archive, AppCDS (raw / gzip) | Cache, AOT (raw / gzip) | Image size, AppCDS → AOT | Training step in the build |
|----------|-----------------------------:|------------------------:|-------------------------:|---------------------------:|
| backend  |             84.8 MB / 20.8 MB |      195.9 MB / 42.5 MB |         598 MB → 728 MB |                8.8 s → 57.2 s |
| frontend |             68.6 MB / 17.0 MB |      132.3 MB / 29.7 MB |         555 MB → 629 MB |               10.3 s → 25.0 s |
| ingest   |             84.7 MB / 21.1 MB |      118.7 MB / 26.7 MB |         530 MB → 567 MB |               10.8 s → 19.4 s |

A pull downloads the gzip column: about 22 MB more for the backend image, 13 MB for the frontend and
6 MB for the ingest. The longer training step is the eager refresh plus the verifying second start;
in the same change the Gradle step got shorter by switching the image build to `bootJar`
(BLD-PERF-01: backend 55 s → 39 s, frontend 50 s → 28 s, ingest 29 s → 24 s), so the whole image
build grows by about half a minute for the backend and not at all for the other two.

## Consequences

- **The images start faster and say so when they cannot.** A refused cache used to be invisible;
  now the build refuses to produce one, the parity check refuses a mismatched merge, and a runtime
  override is an alert. An image started **bare** — `docker run` with no `JAVA_TOOL_OPTIONS` — runs
  JDK 25's default layout (compact headers off) and therefore starts without the cache, exactly as
  it started without the AppCDS archive before; every compose service and Quadlet unit sets the flag.
  Putting it into the entrypoint instead stays rejected for ADR-0180's reason: a command-line flag
  beats `JAVA_TOOL_OPTIONS` and would take away the operator's rollback lever.
- **Training is now a contract with the application code.** A new bean that reaches a database,
  Keycloak, Redis or the backend while the context refreshes fails the image build until it gets a
  stub. That is deliberate — the alternative is the silent half-training this ADR found — and
  `CONTRIBUTING.md` (*Building an app image*) tells a contributor what to do. The image build runs in
  `release-images.yml` and, on `e2e`-labelled pull requests, in `e2e.yml`; it is not part of `ci.yml`,
  so a pull request without the label first meets this failure on `main`.
- **The images are larger** by the difference in the cache sizes above, and the image build is longer
  by the second (verifying) start. The build still runs once per commit (ADR-0137).
- **`app.session.configure-keyspace-notifications`** exists in the frontend. Every deployment keeps
  the default `true`; only the training run sets it `false`.
- **Without a shell in the entrypoint**, one of the two things that kept the images off a
  shell-less (distroless) base is gone; the BusyBox `wget` healthcheck is the other.
- **A Temurin bump owes `JvmStartupCacheRejected` the same re-check** as `JvmNativeThreadExhaustion`
  (`monitoring/README.md`, *After a Temurin bump*): the rejection wording belongs to HotSpot.

## Alternatives considered

- **Keep AppCDS and only fix the training run** (TLS off, eager refresh, a hard check). It would
  have removed the silence and most of the loss, but kept the shell entrypoint and the dynamic
  archive's weaker model (classes only, no linking, no profiles), and it offers no `AOTMode=on` to
  prove acceptance with. With the AOT cache available on the LTS the stack already runs, fixing the
  predecessor would have been the same work for less.
- **Train under the `prod` profile.** Closer to production, but its startup guards reject a
  training configuration by design, and neutralising each guard for the build would make the guards
  themselves conditional.
- **Keep `lazy-initialization`.** Trains a small fraction of the application; the whole point of the
  change is the classes lazy initialisation skipped.
- **A stub server for the OIDC discovery document** (the JDK's `jwebserver`) instead of the stub
  provider. It picks a content type by file extension and the discovery path has none, so the
  document would not go out as JSON; and it would add a process to the build for what a handful of
  properties achieve.
- **Spring AOT (`processAot`), CRaC or a GraalVM native image.** Each changes how the application is
  built or run far beyond a startup cache, and none was asked for.
- **Warn instead of failing the build** on a training or acceptance failure. A warning printed inside
  a BuildKit step reaches no one — it is exactly how the half-trained archives went unnoticed.

## Amendment 1 (2026-09-23) — nothing from the build machine goes into the cache

Two failures, found the day this ADR shipped, both invisible to the local builds its measurements
were taken with:

- **The release builder's tracing variables.** `release-images.yml` builds with a
  `docker-container` BuildKit, and that builder hands every `RUN` step `OTEL_TRACES_EXPORTER=otlp`,
  `OTEL_EXPORTER_OTLP_TRACES_PROTOCOL=grpc` and
  `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT=unix:///dev/otel-grpc.sock`. Spring Boot read them and built a
  gRPC span exporter, which rejects a `unix://` endpoint, so every module's training refresh died at
  `otlpGrpcSpanExporter` and the first release build of this Dockerfile failed in all six build jobs.
  Docker Desktop's default builder, `docker build` in `e2e.yml` and every measurement above inject
  nothing. **The training `RUN` now unsets every `OTEL_*` variable** before the JVM starts — all of
  them, not the three by name, so a BuildKit that adds a fourth cannot bring the failure back.
- **Machine code in the cache.** Creating a cache switches JDK 25's `AOTAdapterCaching` on by
  ergonomics, so the cache also held the interpreter/compiled-code adapters — machine code generated
  for the CPU of the runner that built the image (723 entries in the ingest cache). The first E2E run
  on `main` with these images crashed the backend at start on 10 of 16 runners with `SIGILL` in
  `~AdapterBlob`, after `Saved blob's name … is different from the expected name` and `Failed to link
  AdapterHandlerEntry … in the AOT code cache`; the six runners that started it share the build
  runner's CPU, and nothing guarantees that a host does. **Training now runs with `-XX:-AOTAdapterCaching
  -XX:-AOTStubCaching`**, and the verifying start logs `aot+codecache+init` and **fails the build unless
  the JVM reports `AOT Code Cache is empty`** — so a Temurin update that starts caching another kind of
  code is refused rather than shipped. What stays in the cache — parsed and linked classes and method
  profiles — is data and does not depend on the CPU.

Neither failure reached a host: no image from this Dockerfile had been published.

Readiness does not suffer. A bare context start of the ingest image (`spring.context.exit=onRefresh`,
seven alternating runs, median, including `docker run`): **7.54 s without a cache, 4.85 s with the
cache as first shipped, 4.75 s with the amended cache.** The adapters were never where the gain came
from. The cache sizes are unchanged within 1 % (ingest 117.6 MB, backend 194.1 MB).

`CONTRIBUTING.md` (*Building an app image*) now tells a contributor who changes the training `RUN`
or the base image to build once with a `docker-container` builder, which is the one release uses.

## Amendment 2 (2026-10-31) — the machine-code check refuses what it sees, not the absence of a line

Temurin 25.0.5 (2026-10-20) writes no AOT code cache at all and logs nothing under
`aot,codecache`: neither `AOT Code Cache is empty` nor `Loaded … AOT code entries`, with code
caching switched off or left at its default. The check of Amendment 1 required the *empty* line,
so every app image failed at `[AOT] FAILED: the cache holds machine code` although the cache held
none. Probed on the 25.0.4.1 and 25.0.5 `eclipse-temurin:25-jdk-alpine` images, each with a cache
trained with and without `-XX:-AOTAdapterCaching -XX:-AOTStubCaching`:

| JDK | Code caching | `aot,codecache` lines on the verifying start |
| --- | --- | --- |
| 25.0.4.1 | default (on by ergonomics) | `Loaded 320 AOT code entries from AOT Code Cache`, `Early stubs recorded` |
| 25.0.4.1 | off | `AOT Code Cache is empty` |
| 25.0.5 | default | none |
| 25.0.5 | off | none |

**The verifying start now logs `aot+codecache*` and fails the build on any `aot,codecache` line
other than `AOT Code Cache is empty`.** A cache with code always announces itself (the first row
fails the new check), and any report the check does not know is refused rather than shipped, which
keeps Amendment 1's guarantee. Silence passes, because silence is what a JDK that stores no code
prints. The training flags stay, so a later JDK that switches code caching back on by ergonomics
still writes none.

Rejected: matching only `Loaded N AOT code entries` (a renamed message would pass unseen), and
pinning the base image to 25.0.4.1 (holds back the October security patch for a log line).

## Amendment 3 (2026-12-01) — JDK 27 drops the built-in loaders' parallel-capable registration, and the cache keeps class linking

Since the move to Java 27 ([ADR-0398](0398-the-stack-leaves-the-java-25-lts-for-java-27.md)), every
start of each app logs one warning from Tomcat:
`Registration of org.apache.catalina.loader.ParallelWebappClassLoader as capable of loading classes in parallel failed`.
Production Loki shows it once per start and app on every start since the Java 27 rollout
(2026-11-21), and on none of the roughly fifty starts per app under Java 25 from 2026-11-02 to
2026-11-21, which ran the same kind of cache.

**The cause is a JDK defect in the cache**, not Tomcat, Spring Boot or the entrypoint. With AOT
class linking — the default of `-XX:AOTCacheOutput` — JDK 27 restores `SecureClassLoader`,
`BuiltinClassLoader` and the app and platform loaders as AOT-initialized classes
(`-Xlog:class+init` prints `(aot-inited)`), so their static initializers, which register each of
them as parallel capable, do not run at startup. `ClassLoader$ParallelLoaders`, the registry, is
initialized at startup as usual and then holds only `ClassLoader`. `registerAsParallelCapable()`
succeeds only when the superclass is registered, so it fails for every `URLClassLoader` subclass
created at run time: Tomcat's `ParallelWebappClassLoader`, whose static initializer logs the
warning, and Spring Boot's `TomcatEmbeddedWebappClassLoader` below it. A twenty-line probe shows it
on the image's Temurin 27.0.1.1+4 and on Temurin 27+35: under the cache even
`new URLClassLoader(…)` reports itself not parallel capable; without a cache, with a cache created
with `-XX:-AOTClassLinking`, and on JDK 25 with a cache, it does. The OpenJDK bug is
[JDK-8398809](https://bugs.openjdk.org/browse/JDK-8398809) (hotspot/runtime, a regression), reported
through [adoptium/adoptium-support#1597](https://github.com/adoptium/adoptium-support/issues/1597) and
tracked in #3893. Oracle's triage found JDK 26+16 unaffected and 26+17 affected — the first build
with JDK-8350550 (*Preload classes from AOT cache during VM bootstrap*) — and 28-ea+25 still
affected, so moving to JDK 28 does not remove it either.

**The effect** is a coarser lock: the embedded webapp class loader, the context class loader of
every request thread, takes its own monitor for each load instead of a per-class lock, so loads
through it run one at a time. The archived built-in loaders keep their per-class locks; only
loaders created at run time are affected.

Measured inside each image with its entrypoint's flags and the training stubs, `--cpus 2`,
`spring.context.exit=onRefresh`, wall time inside the container, the variants interleaved, median:

| Image   | Shipped cache | Cache without class linking | No cache | Runs per variant |
|---------|--------------:|----------------------------:|---------:|-----------------:|
| backend |        13.1 s |                      14.7 s |   17.8 s |                5 |
| ingest  |        2.15 s |                      2.95 s |   4.25 s |                7 |

Only the shipped cache logs the warning.

**Decision (@greluc): the cache keeps AOT class linking, and the warning stays visible until a
Temurin update fixes the defect.** Training without class linking would remove the warning and
restore the parallel loader, but costs 1.6 s per backend start and 0.8 s per ingest start in every
deploy's restart window — a third of the cache's gain — for a lock that, once the application is
warm, guards lookups of classes it has already loaded. The logger is not pinned: the line is the
visible sign that the defect is still there. Every Temurin bump re-checks it
([`monitoring/README.md`](../../monitoring/README.md), *After a Temurin bump: re-check the AOT-cache
class-loader defect*); when the line is gone, #3893 closes and this amendment records the fixing
version.

Rejected: training with `-XX:-AOTClassLinking` (the cost above); pinning the
`org.apache.catalina.loader.ParallelWebappClassLoader` logger to `ERROR` (hides a live defect and
the moment it is fixed); re-registering the loaders reflectively under
`--add-opens java.base/java.lang=ALL-UNNAMED` (reaches into JDK internals to silence a log line).
