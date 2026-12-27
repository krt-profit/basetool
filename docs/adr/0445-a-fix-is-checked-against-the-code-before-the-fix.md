# ADR-0445 — A fix is checked against the code before the fix

- **Status:** Accepted — Amendment 1 bounds the runs of the check
- **Date:** 2026-12-10
- **Deciders:** Repository owner (@greluc) — point 4 of the review of build-enforced rules for
  agent-written Java, taken over 2026-12-10
- **Related:** spec REQ-OPS-073 ([`deployment-delivery.md`](../specs/deployment-delivery.md)) ·
  `scripts/ci-fail-before.py` · `.github/workflows/fail-before.yml` · `.github/workflows/pitest.yml`

## Context

A regression test that passes with and without the fix proves nothing, and nothing notices one:
CI runs every test against the head only. Code written by an agent shows the pattern often — the
test exercises the changed code path but asserts something that was already true. The rules said
"every new feature ships with tests" and nothing about fixes.

The weekly PIT run (`pitest.yml`) measures how many mutants the whole suite kills, not whether a
given fix's test detects the bug the fix removes.

Most backend tests start a Spring Boot context on a Testcontainers PostgreSQL and take minutes;
running them twice for every fix doubles that cost. A test that calls a helper the fix adds does
not compile against the code before the fix.

## Decision

1. **A fix ships with a regression test that fails before the fix.** A pull request is a fix when
   its title is a Conventional Commit of type `fix` or it adds a `changelog.d` fragment under
   `### Fixed`.
2. **`fail-before.yml` checks it on every fix pull request.** `scripts/ci-fail-before.py` runs the
   added or changed concrete test classes of `src/test/java` at the head, then once more in a
   scratch worktree where every file the pull request changed outside the test source sets —
   production code, resources, build scripts, scripts, workflows, documentation — is reset to the
   merge base and every file it added there is removed. At least one class that passes at the head
   must fail there.
3. **The job is informative.** It reports `fails-before`, `passes-before`, `inconclusive`,
   `no-test` or `not-a-fix` in the job summary and as an annotation, and stays green. It becomes a
   required, failing check (`--enforce`) by a later decision, once its verdicts have been watched
   on real fixes.
4. **Classes that start a Spring Boot context or a container are listed, not run.** A marker on the
   class or on a superclass up to three levels (including `test-support`) decides. They count as
   inconclusive; `--include-context` runs them too.
5. **A class that fails at the head, or does not compile before the fix, proves nothing** and counts
   as inconclusive, never as a pass. Because a test source set compiles as a whole, a class without
   a result before the fix runs once more alone, with the other selected classes of its module set
   back to the merge base (changed ones restored, added ones removed): one new test of a helper the
   fix adds no longer hides the verdict of the module's other classes.

## Consequences

- A fix whose test would have passed anyway shows a warning on its pull request, where the reviewer
  sees it.
- A fix tested only by a Spring context test stays unchecked until the job runs those classes too.
- A fix whose test depends on a helper the fix adds is inconclusive; a test of the observable
  behaviour through the existing API is checked.
- Each fix pull request costs one extra job of two Gradle test runs of the selected classes.

## Alternatives considered

- **Blocking from the start** — no data yet on how often the verdict is inconclusive or wrong.
- **Reset only `src/main`** — a fix in a script, a workflow, a resource or a template would keep
  its fix in the "before" tree and every test would pass there.
- **Run every test class of the touched modules** — costs the full suite twice and says nothing
  about the fix's own test.
- **Rely on PIT** — weekly, package-scoped and blind to which test belongs to which fix.

## Implementation (2026-12-10)

- `scripts/ci-fail-before.py` with `--detect` (writes `fix=true|false` to `GITHUB_OUTPUT`),
  `--include-context`, `--enforce` and `--selftest`; the self-test runs in `repo-lint.yml`.
- `.github/workflows/fail-before.yml` runs on `opened`, `synchronize`, `reopened` and on a title
  edit, sets up the JDK only for a fix, and checks out the head with full history for the merge base.

## Amendment 1 (2026-12-27) — the runs end once the verdict is settled or the time is up

Decision 5 gives every class without a result before the fix a Gradle run of its own. In a large
pull request one class that does not compile there takes the result from its whole module, so
one single run per class follows. #4552 changes 301 test classes: its single runs take about 18
seconds each, and its job reached the timeout of 60 minutes without a verdict or a summary.

1. **The single runs stop at the first class that fails before the fix.** One such class settles the
   verdict `fails-before`, and further runs cannot change it.
2. **`--budget-minutes` limits all test runs, counted from the start of the script.** When it is
   over, the running Gradle call is ended and no further one starts. `fail-before.yml` sets 45 of
   the job's 60 minutes; the self-test keeps at least ten minutes between the two. Without the
   option, as in a local run, there is no limit.
3. **A class left out is `not-run` and proves nothing.** While one is left out and none has failed
   before the fix, the verdict is `inconclusive`, never `passes-before`. The summary names the
   budget as the reason. If no class with a finished check had a result before the fix, it says
   that as well, because more time would not have helped those classes. A report that Gradle was
   still writing when it was cut counts as no result.
4. **A scratch worktree that cannot be removed is reported and does not cost the verdict**, because
   an ended build can still hold files in it for a moment.

The budget covers the runs at the head too and not only the single runs, because a budget for the
single runs alone could still end after the job's timeout. A higher timeout was rejected: the
number of single runs grows with the pull request, so any fixed timeout is reached again.
