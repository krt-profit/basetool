# ADR-0498 — Pull requests run the whole E2E suite on Chromium and only its browser-sensitive part on Firefox and WebKit

- **Status:** Accepted
- **Date:** 2026-12-23
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-OPS-027, REQ-OPS-066 ([`deployment-delivery.md`](../specs/deployment-delivery.md)), REQ-UI-009 ([`ui-design-system.md`](../specs/ui-design-system.md)) · supersedes [ADR-0312](0312-pull-requests-run-the-e2e-suite-on-two-device-classes.md) · amends [ADR-0425](0425-the-e2e-suite-runs-in-two-shards-per-matrix-cell.md), [ADR-0317](0317-the-e2e-image-build-reads-a-registry-cache-that-only-main-writes.md) · [ADR-0499](0499-the-build-runs-in-two-jobs-and-only-ci-on-main-writes-the-gradle-caches.md)

## Context

A pull request with the `e2e` label ran 12 jobs (3 engines × 2 device classes × 2 shards), the
nightly run 36. The organisation has 20 concurrent runners, so one pull request took more than half of
them for about half an hour. In the measured run the 12 jobs took 265 runner-minutes, the longest
29 minutes.

Two properties of the suite make most of that repetition:

- **The device axis reached one class.** `e2e.device` was read by `TouchClassLayoutE2eTest` alone.
  Every other class opens its contexts with the viewport it needs, so each additional device class
  ran the same flows with the same viewports once more.
- **Most flows do not depend on the engine.** They post forms and read the rendered result. What
  differs between engines is layout, touch, pointer and keyboard handling, cookies and navigation,
  the number and date fields, and script loading. About a quarter of the classes test that.

The images are built once per run. In a measured build of 704 seconds, the training runs of the Java
AOT cache (ADR-0209) took 127 seconds on the critical path and the dependency layers 281 seconds,
because the layer cache was refreshed by the nightly run only: a change of a build file made every
pull request until the next night download the dependencies again.

## Decision

1. **There is no device axis.** `TouchClassLayoutE2eTest` measures every device class it declares in
   one job; `-Pe2e.layoutDevices` restricts it to a list.
2. **On a pull request Chromium runs the whole suite in two shards.** Firefox and WebKit run one job
   each with the tests tagged `browser-sensitive` (`-Pe2e.tag`), and measure the layout on `375x812`
   and `1600x900`. That is 4 jobs.
3. **The nightly and every manual run keep everything on every engine**: 3 engines × 2 shards, no tag,
   all device classes. That is 6 jobs.
4. **A test is tagged `browser-sensitive` when its result depends on the engine**: measured geometry,
   touch or pointer events, focus and keyboard, cookies and navigation, native form controls, the
   clipboard, script loading. A flow that only submits and reads is not.
5. **A draft runs no suite.** The gate excludes drafts, and `ready_for_review` starts it.
6. **A pull request's images carry no AOT cache** (`AOT_TRAINING=false`), unless it changes
   `docker/app/`. They start slower and never leave the run. Every other build trains: the release images, the sandbox images, the nightly E2E
   run and the cache refresh.
7. **`e2e-image-cache.yml` refreshes the image cache on `main` when a build file changes.** Only
   `main` writes it, as before (ADR-0317).
8. **`check_e2e_matrix.py` holds the matrix to this**: every engine runs each of its shards once, the
   nightly list is unrestricted, and only Firefox and WebKit on a pull request may be reduced.

Within the suite, a repeated sign-in of the same account reuses its Keycloak session and only starts a
new application session, and `DialogA11yE2eTest` exercises the dialogs of the page shell once instead
of on every page.

## Consequences

- A defect that only Firefox or WebKit shows in an untagged flow is found by the nightly run, not on
  the pull request. This is the price of the change; the fix then tags the test that found it.
- A pull request holds 4 E2E runners instead of 12.
- An application change that breaks the AOT training, such as a bean that needs a service while the
  context starts, is found by `release-images.yml` on `main` and no longer on a pull request that
  carries `e2e`. That build fails and publishes nothing, so no host gets such an image.
- A draft pull request has no E2E result until it is marked ready.

## Alternatives considered

- **All three engines in full, without the device axis.** 6 jobs instead of 4, and the added two run
  flows whose result no engine changes.
- **Chromium only on pull requests.** Cheaper still, but the engine-specific defects this suite has
  found before would reach `main` first.
- **Selecting classes by changed files.** The mapping from a source file to the flows it affects is
  not known to the build, and a wrong mapping is a silent gap.
- **More shards.** Shortens one run, but takes the runners the other pull requests wait for.
