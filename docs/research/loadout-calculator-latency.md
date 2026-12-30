# Loadout calculator latency on large ships

The pre-release test on 2026-12-29 met [REQ-LCALC-007](../specs/loadout-calculator.md)
at each concurrency level. Keep the 300 ms target and the `LoadoutCalculatorSlow` warning
in [REQ-LOADOUT-054](../specs/hangar-loadouts.md). At 30 concurrent clients, 999 of 1,000
requests finished within the target. The slowest took 385 ms.

## Workload

Import a reduced LIVE catalogue with p4kx 0.5.7 (game build 5.0.205.51942) into an isolated
PostgreSQL 18.7 test database, collect planner statistics and rank eligible ship types by
port count. All 117 types with stored ports were eligible. Exercise the five largest
through `POST /api/v1/loadouts/ships/{shipId}/calculation` as one synthetic member.
For each type, try the factory equipment and a loadout with compatible replacements,
crafted parts and firing assignments. Check that the edited loadouts use no stand-ins.

After 2,000 warm-up requests, measure 200 requests per row and equipment choice on one
client. Each pair of times gives the p95 in milliseconds for the whole MockMvc request
and the calculation timer, respectively.

| Ports | Slots | Edited entries | Crafted | Factory (ms) | Edited (ms) |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 712 | 138 | 77 | 21 | 35.6 / 26.9 | 45.0 / 36.2 |
| 691 | 100 | 26 | 25 | 31.9 / 23.9 | 41.0 / 32.5 |
| 474 | 77 | 43 | 33 | 29.9 / 21.8 | 36.0 / 28.4 |
| 469 | 31 | 17 | 16 | 27.9 / 21.2 | 38.1 / 30.7 |
| 456 | 59 | 19 | 17 | 27.3 / 20.4 | 36.3 / 28.8 |

Then cycle through the five edited loadouts, sending 1,000 requests per concurrency
level. Every request returned HTTP 200 and recorded one duration. The session used a
local Gradle test fixture with Spring Security and a test JWT. Both application-wide and
per-subject rate limits were disabled. Java 27+35 ran with a 4 GiB heap, G1, three processors
reported to the JVM and a pool of 30 database connections. The processor setting does
not enforce a CPU quota. The pool in production is larger. Neither the catalogue nor
the member fixtures are included here.

| Clients | Request p95 (ms) | Within 300 ms | Timer p95 (ms) | Timer within 300 ms |
| ---: | ---: | ---: | ---: | ---: |
| 1 | 38.7 | 100 % | 30.8 | 100 % |
| 3 | 30.2 | 99.9 % | 23.8 | 99.9 % |
| 10 | 44.2 | 100 % | 33.7 | 100 % |
| 30 | 102.6 | 99.9 % | 78.2 | 99.9 % |

## Interpretation

The calculation timer measures the application work inside the transaction. The request
measurement also includes the web filters, transaction boundary and JSON response. Neither
measurement includes a browser, network latency or production traffic.

Coverage instrumentation matters under contention. In an initial diagnostic run with
JaCoCo on the previous implementation, the 30-client p95 was 350.8 ms for the request and
296.1 ms for the timer. An intermediate implementation reached 362.6 and 316.3 ms.
The measurements above use the server's ordinary execution mode without the coverage
agent. A reference run on the previous implementation in that mode reached 150.4 and
116.7 ms at 30 clients. Local background work varied between runs, so these numbers
cannot isolate the effect of any single code change. Regular test and CI coverage remain
enabled.

The calculation reads the component values in one batch, collects part keys while
walking each tree and looks up the current build once. Statement-count tests guard the
database reads on a fixed fixture. The load test exercises a burst. The separate
`loadout_calculator_slow_test.yml` promtool cases cover the sustained 15-minute window,
the minimum sample count, exactly 95 % within 300 ms, and a breach. Recheck the
Loadouts dashboard and slow calculation alert on the production rollout.
