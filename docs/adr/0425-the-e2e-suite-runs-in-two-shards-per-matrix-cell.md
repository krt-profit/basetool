# ADR-0425 — The E2E suite runs in two shards per matrix cell

- **Status:** Accepted — amended by [ADR-0498](0498-pull-requests-run-the-whole-e2e-suite-on-chromium-and-the-browser-sensitive-part-on-the-others.md) (2026-12-23: shards belong to an engine, there is no device axis and no `max-parallel`)
- **Date:** 2026-11-30
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-OPS-066, REQ-OPS-027 ([`deployment-delivery.md`](../specs/deployment-delivery.md)) · amends [ADR-0312](0312-pull-requests-run-the-e2e-suite-on-two-device-classes.md) · [ADR-0310](0310-the-superseded-check-runs-only-on-a-main-push.md) (runner budget) · [ADR-0200](0200-e2e-images-are-built-once-per-run-and-shared-as-an-artifact.md)

## Context

Each `E2E flows` job of `e2e.yml` boots one stack and runs the whole suite on it, one class after
another, under a 45-minute job limit. The job durations of the 26 pull-request run attempts that ran
the suite between 2026-11-26 and 2026-11-30:

| leg | green jobs | median | p90 | max | cancelled at 45 min |
|---|---:|---:|---:|---:|---:|
| chromium, 375x812 | 23 | 32.2 | 35.2 | 35.6 | 0 |
| chromium, 1600x900 | 24 | 31.5 | 37.6 | 38.5 | 0 |
| firefox, 375x812 | 21 | 39.5 | 44.9 | 44.9 | 3 |
| firefox, 1600x900 | 16 | 40.8 | 43.5 | 44.7 | 6 |
| webkit, 375x812 | 22 | 36.2 | 44.1 | 44.6 | 1 |
| webkit, 1600x900 | 19 | 37.2 | 42.8 | 44.0 | 2 |

Nine of the 26 attempts lost at least one leg to the limit while every test that had run passed. The
eleven attempts that came back fully green took a median of 42.5 minutes for their slowest leg. A
runner that is uniformly a third slower (run `46413757385`: the same 509 tests, Chromium at 33.8
instead of 25.4 minutes of test time) is enough to cross the limit.

The suite grows with every feature. The nightly median of the Firefox jobs that finished was 22 to
26 minutes from 17 to 31 October, 28 to 34 minutes from 3 to 11 November and 34 to 45 minutes from
18 to 29 November; the nightly test count went from 465 on 22 November to 504 on 29 November. On
eight of the twelve nights from 18 to 29 November at least one leg was cancelled at the limit.

Per class, from the JUnit results of four Firefox and WebKit legs of the nightly run of 29 November:
174 classes take 38 to 42 minutes. The heaviest, `DialogA11yE2eTest`, takes 4.8 to 5.7 minutes; the
ten heaviest together take 39 %. A job spends about four minutes outside its tests: one minute of
setup steps, about one and a half to start Gradle and compile, and about one and a half to boot and
seed the stack.

The organisation's free plan runs 20 jobs at a time (ADR-0310). A pull request runs 6 E2E jobs
(ADR-0312); the nightly matrix runs 18.

## Decision

**Every `(browser, device)` cell runs in two shards, each on its own runner and its own stack.**

- `e2e.yml` gains a `shard: [1, 2]` matrix axis and the job variable `E2E_SHARDS: 2`; each job
  passes `-Pe2e.shard=<shard>/<E2E_SHARDS>`, which `e2eTest` hands to the test JVM.
- `TestShardFilter` in `test-support`, registered as a JUnit post-discovery filter for the `e2e`
  source set, keeps a test when `Math.floorMod(name.hashCode(), total) == index - 1` for the fully
  qualified name of its top-level class. The assignment needs nothing but the name, so the shards
  together run every class exactly once, and a nested class stays with its outer class.
- `strategy.max-parallel: 18` keeps the nightly run (36 jobs) at the 18 runners it held before; a
  pull request runs 12 jobs.
- `timeout-minutes` stays 45. A shard of desktop Firefox, the slowest leg, needs about
  4 + 37 / 2 ≈ 22.5 minutes; on the third-slower runner about 30.
- `check_e2e_device_matrix.py` fails when the shard axis misses or repeats a shard of
  `1..E2E_SHARDS`, or when the run step stops passing `-Pe2e.shard`; `E2eShardWiringTest` fails when
  `e2eTest` stops handing it to the filter.

## Consequences

- **A pull request's E2E result arrives in about 23 minutes instead of 41 to 45**, and a slow runner
  no longer cancels a green run. On the four measured legs the hash split holds 18.5 and 19.0, 19.1
  and 19.2, 20.4 and 20.7, 21.0 and 21.2 minutes of class time.
- **A pull request holds 12 runners for about 23 minutes** instead of 6 for about 41: the same
  runner-minutes plus the fixed four minutes of six more jobs, roughly a tenth more.
- **The nightly run takes two waves of 18 jobs**, about as long as one wave took before.
- **A class shares its stack with half of the suite.** `TouchClassLayoutE2eTest` still runs last, but
  only after the flows of its own shard, so the tables it measures hold that shard's rows.
- **The split follows names, not durations.** A new heavy class can tip the balance; the split is
  checked against measured class times when a shard's median passes 30 minutes, and the remedy is a
  higher `E2E_SHARDS`.
- Job names and artifact names carry the shard: `E2E flows (firefox, 1600x900, shard 2)`,
  `e2e-artifacts-firefox-1600x900-shard-2`.
- ADR-0312's "every test class still runs in every pull-request cell" becomes "in one of the shards
  of every pull-request cell".

## Alternatives considered

- **Raise the job limit to 60 or 70 minutes.** No extra runners, but a pull request keeps waiting
  41 to 45 minutes for its slowest leg, and at the nightly growth of about 15 minutes in a month the
  new limit is used up within weeks.
- **Move the heaviest classes into a job of their own.** `DialogA11yE2eTest`,
  `AccessibilitySmokeE2eTest` and `JobOrderMoneyE2eTest` take about a quarter of a leg. A third job
  per cell costs the same fixed four minutes as a shard, splits less evenly, and the rest of the suite
  keeps growing.
- **Three shards.** 18 jobs per pull request, the load ADR-0312 removed. Kept as the next step when
  two are no longer enough.
- **Run classes in parallel inside one job, against one stack.** The classes share accounts and
  global state such as the bank wipe; concurrent classes would interfere.
- **Split by measured durations from a committed timing file.** Balances better, but the file is
  out of date with every new class and needs a job to refresh it.
