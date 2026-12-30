# ADR-0502 — The backend's tests run in two parallel jobs

- **Status:** Accepted · amended by [ADR-0521](0521-bounded-main-build.md)
- **Date:** 2026-12-26
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-OPS-074, REQ-OPS-066, REQ-OPS-041 ([`deployment-delivery.md`](../specs/deployment-delivery.md)) · amends [ADR-0499](0499-the-build-runs-in-two-jobs-and-only-ci-on-main-writes-the-gradle-caches.md) · [ADR-0425](0425-the-e2e-suite-runs-in-two-shards-per-matrix-cell.md)

## Context

ADR-0499 gave the backend a job of its own and named the next step: split its tests when they grow.
That job now takes 20 to 38 minutes, depending on the runner, and the limit is 45. In one of the slow
runs its 14,925 tests held two JVMs for 30 of 36 minutes. A suite a fifth larger can be cancelled on a
slow runner, and a cancelled job says nothing about the code.

A third test JVM does not fit into the runner's 16 GB (ADR-0499).

## Decision

1. **`-PbackendTestParts=<n>` replaces `:backend:test` by the tasks `testPart1` to `testPart<n>`.**
   Each hands its part to the `TestShardFilter` the E2E suite already uses, which assigns a class by the
   hash of its name (ADR-0425). `test` itself runs nothing then and depends on the parts, so `build`
   still means the whole suite. The parts never run at the same time in one build. Without the
   property nothing changes, so a local run and `fail-before.yml` keep the one `test` task.
2. **`ci.yml` sets the property to 2 for every job.** One job runs part 1, one runs part 2 with all
   other checks of the backend, and *everything else* stays as it is.
3. **A following job judges the parts together.** It takes over the JUnit results and the JaCoCo
   execution data of both, fails unless every test class ran in exactly one part, and checks the
   unchanged coverage floors against the merged data. The expected classes come from `testInventory`,
   a dry run of the unsplit suite, so the check does not rely on the filter it judges.
4. **`Build, Test & Lint` requires that job as well.** A part that fails, is cancelled or does not run
   leaves it without success.
5. **`main` runs `build` with the same property**, so the parts' entries of the merge group's build
   cache fit there.

## Consequences

- The gain is on slow runners and in the distance to the limit. The two measured runs took 23 and 28
  minutes against a median of 25 before, so a normal run gets hardly faster.
- A run that executes the backend's tests costs about 17 runner minutes more, 53 and 54 against a median
  of 37 before.
- The next step, a third part, changes `ci.yml` in four places: the property's value, one more leg of the matrix, and the task
  lists of the last leg and of the coverage job with its results check. `check_ci_build_jobs.py` derives
  the exact shape from the property and fails until all of them match.
- A pull request holds three runners for the build instead of two. The backend is compiled in both of its jobs
  and its production code again for the coverage report, and an application context that classes of both
  parts use starts in both (REQ-OPS-041).
- The hash knows nothing of a class's duration. One slow class makes its part slower, which is a reason
  to speed that class up.
- A push to `main` without a merge group's cache runs both parts and everything else in one job, longer
  than the unsplit backend job took. A run cut off there writes no Gradle caches, so only this job may
  take 60 minutes. No pull request waits for it.

## Alternatives considered

- **A list of classes per part, balanced by their duration.** Better balanced on the day it is written,
  and a file to maintain with every new test class.
- **The same `test` task with the shard as a property.** The entries of the build cache would not fit the
  full build on `main`, which would then run the suite again.
- **A split by package or by tag.** The slowest classes sit in one package, and a class without a tag
  would run nowhere.
- **Handing over the parts' build-cache entries instead of files.** A part that came from the cache
  itself is not among the entries a job added, and the following job would run its tests again.
- **A higher limit for the jobs a pull request waits for.** It hides the growth, and the merge queue waits
  for the longest job.
