# ADR-0472 — The route search is pure Java without a native solver

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-032…038,
  REQ-TRADE-044, REQ-TRADE-045) · [ADR-0197](0197-shipped-dependencies-pass-a-gpl-compatible-licence-gate-and-are-listed-on-a-public-page.md) · #3454 ·
  #3459 · #3489 · #3490

## Context

The data is small: about 160 commodity terminals and a few thousand profitable terminal pairs. For a
fixed stop order the cargo plan is a min-cost flow, or a small LP once a budget binds; the hard part
is choosing the stops. OR-Tools brings glibc JNI libraries against the Alpine/musl image, about
107 MiB of native jars and likely EPL-2.0 COIN-OR parts, which ADR-0197's licence gate refuses, with
an unpredictable run time. Timefold pins only a list prefix, so forced stops at a free position and
the cargo plan would be custom code around it anyway. A MILP was too slow to predict. ojAlgo is
pure Java, MIT-licensed and without dependencies. The owner wants searches of up to 10 stops.

## Decision

1. The route search is **our own pure-Java code** in the `traderoute` module's framework-free core.
2. **2 stops:** exhaustive over all ordered terminal pairs, exact.
3. **3 to 10 stops:** beam search, then local search (insert, remove, relocate, swap, replace) up to
   a local optimum, deterministic. The beam scores a stop order **independently of n**, so a longer
   search never returns a worse route.
4. **Exact cargo plan per stop order:** our own min-cost flow, and an **ojAlgo** LP when cash binds
   or for a convoy's per-ship plan. ojAlgo would load a system BLAS library where it finds one and
   the JVM allows native access, as the test JVMs do and production's need not. That would make a
   plan depend on the host, so the one class that uses ojAlgo sets `ojalgo.native.library=none`
   before ojAlgo's classes load, in every JVM.
5. **Two limits:** a search limit and a route limit, both 10; startup fails when the search limit
   exceeds the route limit.
6. **Edit blocks reuse the core:** re-plan cargo with a keep mode, optimise with pinned stops,
   candidates for a position with an onward estimate (the best single hop after the candidate), and
   alternative commodities at a stop; each takes an optional fixed prefix, which serves both a
   flight's frozen part and the hold mode of building stop by stop.
7. **Quality gate:** a seeded synthetic corpus; up to 4 stops an exhaustive reference (at least
   99 % of the optimum on every instance, the optimum on at least 90 %); monotonicity in n up to 10.
   A benchmark on a live snapshot reports run times and does not gate CI.

## Consequences

- One small dependency (ojAlgo) enters the catalog, the verification metadata and the licence gate;
  no native library enters the image.
- Above 4 stops quality rests on the heuristic and the monotonicity gate, with no exact reference.
- A 10-stop search costs about ten times a 5-stop search (an estimate); the job layer bounds it with
  a deadline and its own slot ([ADR-0473](0473-route-computations-are-redis-held-jobs-with-a-shared-result-cache.md)).

## Alternatives considered

- **OR-Tools:** glibc natives, image size, licence and run-time risk.
- **Timefold:** only prefix pinning; the cargo plan and free forced stops stay custom.
- **A MILP over stops and cargo:** exact but unpredictable run time.
- **A search limit of 5 with longer routes only through editing:** the owner chose 10 for the search
  itself.
