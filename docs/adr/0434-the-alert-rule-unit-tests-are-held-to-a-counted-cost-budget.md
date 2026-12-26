# ADR-0434 — The alert rule unit tests are held to a counted cost budget

- **Status:** Accepted — amended 2026-12-02 (the seventeen one-hour files) and 2026-12-26 (shorter
  timelines), see below
- **Date:** 2026-12-02
- **Deciders:** Repository owner (@greluc)
- **Related:** spec REQ-OPS-069 ([`deployment-delivery.md`](../specs/deployment-delivery.md)) · REQ-OPS-044 (required checks on the merge group) · [ADR-0425](0425-the-e2e-suite-runs-in-two-shards-per-matrix-cell.md) (the same problem for the E2E suite)

## Context

`Container checks` in `repo-lint.yml` is a required check with a 20-minute limit. Its step
`prometheus-rules / Run alert rule unit tests` runs `promtool test rules` once per file of
`monitoring/prometheus/tests/`, four files at a time (`xargs -P "$(nproc)"` on a four-core runner).
In the twelve green Repo Lint runs of 2026-12-02 the job took 12.2 to 19.6 minutes and the step
10.3 to 17.6; a run on a pull request was cancelled at the limit.

promtool evaluates every rule a test file's `rule_files` load once per `evaluation_interval`, from 0
up to the latest `eval_time` of each test group. A file therefore costs

    sum over its groups of (latest eval_time / evaluation_interval + 1) × rules loaded

rule evaluations. Against the per-file durations of two runs, reconstructed from the log
timestamps, that count predicts the time of every file within a few percent: about 68 µs per rule
evaluation on a fast runner, 120 µs on a slow one. The 142 files cost 33.5 million rule
evaluations, 38 and 64 minutes of CPU time on those two runners. On 2026-11-17 the 118 files of the
day cost 26.5 million, on 2026-11-24 128 files 29.3 million.

Fifteen files held two thirds of it. The fourteen `exchange_*_surge_*` tests evaluated
`business.yml` (133 rules) every minute for 170 hours, 10,201 times each, although their input
samples are 30 minutes apart and their alerts hold for 5 or 15 minutes;
`scwiki_item_stats_missing_test.yml` did the same for 72 hours in five groups. Production evaluates
every 30 seconds, so the tests' one-minute grid is already coarser than production's.

The step was parallel already; one container start per file costs about a second, under 3 % of the
time.

## Decision

**The cost of the alert rule unit tests is counted against a budget, and an expensive test evaluates
no finer than its rule needs.**

- `scripts/check-promtool-test-cost.py` computes the count above for every test file and fails
  `Container checks` when the sum exceeds **12 million rule evaluations**, naming the costliest
  files. It runs before the unit-test step, after its self-test, and takes under a second.
- 12 million rule evaluations are about six minutes of the step on the slowest runner measured
  (12 M × 120 µs over four workers): with the job's other steps at about two minutes, a third of
  the limit stays free.
- **A test file may raise `evaluation_interval`** when the interval divides every `eval_time` in the
  file and the `for:` and `keep_firing_for:` of each alert it tests, and the tested alert reads no
  recorded series. The coarse grid then evaluates the alert at a subset of the one-minute grid's
  timestamps: for an alert without `keep_firing_for:`, a result that is silent on the coarse grid is
  silent on the fine one, and an alert that fires on the fine grid fires on the coarse one. For
  such an alert, the coarse grid misses only an expression that drops out for less than one interval
  inside the `for:` window, the blind spot the one-minute grid already has against production's 30
  seconds.
- **Every test group sets its own input `interval:`**, because it otherwise follows
  `evaluation_interval` and a coarser grid would thin out the input series. All 142 files already
  do.
- The 38 files that cost more than 100,000 rule evaluations each and whose alerts allow it evaluate
  at the largest such interval of 2, 5, 10, 15, 30 or 60 minutes: the surge tests at 5 or 15, the
  scheduled-job tests at 10, the multi-day host, drill, container-cleanup and catalogue tests at 60.
  The total falls to
  8.0 million and every file passes unchanged.
- The unit tests stay in `Container checks` and run as before.

## Consequences

- The unit-test step needs about a quarter of the CPU time it needed, roughly 2.5 to 4 minutes on
  the runners measured.
- The required check keeps its name; the ruleset of `main` is not touched.
- A new long test at the default interval fails the budget on its own pull request, with the files
  to coarsen named, instead of timing out somebody else's.
- The budget is half again the cost of today's tests. When the tests outgrow it with every file at
  its coarsest exact interval, the files are sharded across jobs (see below) and this ADR moves the
  budget with the limit.
- Seventeen files already evaluated at one hour against alerts that hold for 10 to 30 minutes
  (`audit_domain_silence_alerts_*`, `loaner_matrix_*`, `staleness_never_succeeded_sentinel_test.yml`).
  For them the `for:` rounds up to an hour, so their silent cases can pass where the alert would fire
  at the production grid. This decision does not change them.

## Alternatives considered

- **Raise the limit.** The cost grew by a quarter in 15 days; a higher limit postpones the next
  cancellation and leaves the cost unseen.
- **Move the unit tests into a job of their own.** A separate limit, but the same 64 CPU minutes on
  four cores, and the new check has to join the required checks of `main`, a ruleset change.
- **Shard the files across a matrix of jobs.** Scales with runners, but adds checks to the ruleset
  and spends several job set-ups on what one job does once the cost is cut. Kept as the next step.
- **One container for all files, or more parallelism.** The step already keeps all four cores busy;
  container starts are under 3 % of the time.
- **Split `business.yml` so that a test loads fewer rules.** Cuts the cost of every business test,
  but moves the production rule layout for a CI concern; open on its own merits.
- **Time the step instead of counting.** The same files took 1.7 times as long on one runner as on
  another the same day; a timed gate would be flaky where the count is exact.

## Amendment — 2026-12-02: the seventeen one-hour files

The seventeen files named under *Consequences* evaluate on an exact grid: the audit-domain silence
tests at 15 minutes (`AuditDomainSilenceAnomaly` has `for: 1h` and `keep_firing_for: 15m`), the
loaner-matrix and sentinel tests at 10 minutes.

- **A grid finer than the input needs denser inputs.** Their groups took one sample an hour, which
  the one-hour grid always met. On a finer grid an instant selector finds no sample between two
  inputs more than 5 minutes apart, Prometheus' lookback, and the alert drops out of that
  evaluation; a silent case then passes for that reason alone. Groups whose alert reads an instant
  selector take inputs every 5 minutes; the one group that reads only a range keeps its hour.
- **The fourteen one-domain audit files become two.** They shared one input timeline and differed
  in the domain label only. One group now runs that timeline for every domain and asserts the exact
  set of firing alerts at 400, 760 and 1,490 hours; a second keeps the backend-down case. Their
  30-day scenarios stay as they were, at a fifth of what fourteen files cost on the 15-minute grid.
- **The loaner-revision test starts its age gauges near the threshold**, so it reaches the same
  ages within two hours instead of ten days.

The total moves from 8.0 to 8.6 million rule evaluations.

## Amendment — 2026-12-26: shorter timelines

By 2026-12-26 the tests of `main` cost 11.0 million rule evaluations again. Every new rule also raises
the cost of every test that loads its file: `business.yml` grew from 133 to 153 rules. The budget
stays at 12 million; the tests evaluate less:

- **A group that only waits for an age starts late.** promtool's `start_timestamp` moves the group's
  clock, so a check of a gauge that is 8 days old runs for two hours instead of 218. Every `eval_time`
  then counts from that start, and so does the cost. This holds only where the alert reads no range
  longer than the group: an `increase` over a week still needs the week.
- **Cases of one alert over the same timeline share a group.** The thirteen week-long surge files are
  three, one client per case, and assert the exact set of firing alerts, as the audit-domain files do.
- **A long group leaves a file of short ones.** `evaluation_interval` holds for the whole file, so one
  50-hour group beside a 14-minute one pays the fine grid throughout.
- **A recorded series may stay on a coarse grid** when its recording rule stands before the alert in
  the same rule group: Prometheus evaluates a group in order, so the alert reads the value of the same
  evaluation. `ClientErrorSpike` is tested at 30 minutes on that ground.
- **The backend-down case of `AuditDomainSilenceAnomaly` runs four hours.** The increase of a counter
  that never moved is zero over any window, so the case needs a quiet domain, not a quiet month. A
  second group shows that the same series fires while the backend is up.
- **Ten files that still evaluated at one minute take a coarser exact interval**, nine of them the
  coarsest. `exchange_catalog_alerts_test.yml` evaluates at 10 minutes, not 30: its silent check at
  2 hours notices when the `for:` of `ExchangeCatalogLimitSustained` is cut from 2 hours to 110
  minutes. At 30 minutes it notices 90 minutes, but not 100.

Three limits of a coarser grid belong to the decision above. An alert that fires on the coarse grid
need not fire on the fine one, because a gap between two grid points that resets `for:` is not seen.
A silent check pins `for:` only to within one grid step. An alert with `keep_firing_for:` can be
silent on the coarse grid and fire on the fine one: where the coarse grid sees too little of the
`for:` time, the alert never fires and there is nothing to keep. A file on a coarser grid than one
minute therefore also passes at 30 seconds, production's interval.
`p4k_import_due_alerts_test.yml` and `purchasing_settlement_overdue_test.yml` did not, because their
inputs lay an hour apart; they take them every 5 minutes now.

**The cost check verifies the grid as well.** It reads the same files, so it also fails when an
`evaluation_interval` does not divide an `eval_time` or the `for:` or `keep_firing_for:` of a tested
alert. The tests of `P4kScmdbSetMismatch` and `StoragePlaceUnconfirmed` evaluated every hour against
a `for:` of 10 minutes. They evaluate every 5 minutes around the threshold of 7 days, where a `for:`
of 5 or 15 minutes fails them.

The total moves from 11.0 to 4.4 million rule evaluations. The old and the new tests were compared on
1,065 generated broken variants of the touched rules, one spot broken in each; all 516 that failed
the old tests fail the new ones. That holds for the variants that were run, not for every possible
one. A review found others that only the old tests noticed, among them `ScWikiOrphanSweepStandingDown`
with `== 3` for `>= 3` and a condition on `minute()` in the certificate alerts, which no rule uses.
Both tests stay at one hour. The orphan-sweep test still notices a higher threshold and a missing
alert there.
