# ADR-0499 — The build runs in two jobs, and only CI on `main` writes the Gradle caches

- **Status:** Accepted · amended by [ADR-0502](0502-the-backends-tests-run-in-two-parallel-jobs.md): the backend's tests run in two jobs
- **Date:** 2026-12-23
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-OPS-074, REQ-OPS-044, REQ-OPS-049, REQ-OPS-054 ([`deployment-delivery.md`](../specs/deployment-delivery.md)), REQ-MOD-005 ([`module-boundaries.md`](../specs/module-boundaries.md)) · amends [ADR-0276](0276-every-main-push-gets-its-own-ci-run-and-a-superseded-one-skips.md), [ADR-0325](0325-dependencies-are-checked-against-the-github-advisory-database.md) · [ADR-0246](0246-pull-requests-merge-through-a-merge-queue-not-the-strict-up-to-date-policy.md), [ADR-0310](0310-the-superseded-check-runs-only-on-a-main-push.md), [ADR-0498](0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md)

## Context

`Build, Test & Lint` ran `./gradlew build` in one job. In a measured merge group it took 26 minutes:
everything but the backend's tests was done after about 14 minutes, running beside them on the same
four cores, and the backend's tests alone ran for 18.

The merge queue tests one pull request per group, and `main` then moves to exactly the commit the
group tested (ADR-0246). The push run repeated the whole build, Repo Lint and the vulnerability scan
on that same commit.

The Actions caches held 10.7 GB against the limit of 10 GB. Pull requests read only the caches of
`main`, so an evicted entry costs every one of them. Several workflows on `main` each wrote a Gradle
entry of their own, and the browser cache was keyed on the whole version catalog, so every dependency
bump stored the same browsers again.

## Decision

1. **`ci.yml` builds in two parallel jobs**: `:backend:build`, and `build -x :backend:build` with the
   exchange baseline, the SBOM check and the configuration-cache check. Together they run every task of
   `./gradlew build`.
2. **`Build, Test & Lint` stays the required check** and becomes the job that judges the others. It
   runs with `always()` and fails unless the build jobs of its event succeeded, because GitHub counts
   a skipped required job as passed.
3. **A merge group hands its new build-cache entries to `main`.** Its jobs upload them as artifacts;
   the push run looks up the successful merge-group run of the same commit in this repository, takes
   them over and runs the full `./gradlew build`. The build cache addresses an entry by its inputs, so
   an entry that does not fit is not used. Without such a run or artifact, the push run builds
   everything itself.
4. **Only the protected `main` push writes the Gradle caches and receives the configuration-cache
   encryption key.** Read-only jobs can reuse dependencies and task outputs. They generate their own
   local configuration cache. Release jobs can opt out of restoration entirely.
   A workflow calls `setup-jdk-gradle` itself: inside another local composite action its post step
   loses `cache-read-only` ([actions/runner#2030](https://github.com/actions/runner/issues/2030))
   and saves over 1 GB per pull request.
   The Playwright browsers are keyed on the Playwright version and saved only on `main`.
   `cache-janitor.yml` follows every CodeQL run, also on a pull request: GitHub's managed Code Quality
   analysis saves 1.2 GB per push, and six such entries held 7.3 of 11.2 GB. The janitor checks out
   and runs only the default branch's script.
5. **Repo Lint does not run on a push to `main`** but every night. Every pull request and merge group
   still runs it, and a failed nightly run opens an issue.
6. **The vulnerability scan runs daily, and on a push only when a dependency file changed.** The six
   dependency lists are scanned in one job, and at most five runtime images at a time.
   Pull requests and dispatches off `main` use read-only jobs. The jobs on protected `main` use
   the same checks and can also upload results to code scanning.
7. **The Modulith documentation is written by a weekly run** (`:backend:moduleDocumentation`), not by
   `:backend:test`. `ApplicationModules.verify()` stays in `ModularityTest` and gates every pull
   request.
8. **A pull request builds only the sandbox images its files go into, for amd64.** A push to `main`,
   a release tag and a change of the build definition build all of them for both architectures.
   The same local action checks each image in either a read-only validation job or a publishing job.
   Only protected `main` and a protected release tag verified on `main` may publish packages.

## Consequences

- The backend's tests decide how long the build takes. If they grow, the next step is to split them.
- A pull request holds two runners for the build instead of one, for less time in total.
- The artifacts of a merge group are trusted on `main`. A merge group runs only for a commit the queue
  accepted, and the lookup requires the same repository workflow, the same commit and a success, so
  the entries come from a run of the very code `main` would build.
- A finding that a new advisory or an expired pin causes shows up in the nightly or daily run, not on
  the next push.
- A pull request that breaks a sandbox image on arm64 only is found by the push to `main`.

## Alternatives considered

- **A third backend test JVM in the backend job.** Each may take a 4 GB heap; with the Gradle daemon and
  the database containers that exceeds the runner's 16 GB, and the one run that tried it lost its
  runner during the tests.
- **No build on a push to `main`.** Nothing would write the caches pull requests read.
- **Splitting the backend's tests into shards now.** Each shard compiles the backend and starts its
  own contexts (REQ-OPS-041). Worth it only once the two-job split is measured.
- **A remote build cache.** Another service with write credentials, for what one artifact does.
- **Larger runners.** Not available on the organisation's plan.
