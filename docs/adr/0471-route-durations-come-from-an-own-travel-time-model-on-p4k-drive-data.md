# ADR-0471 — Route durations come from an own travel-time model on P4K drive data

- **Status:** Accepted — amended by
  [ADR-0481](0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md)
  (the model lives in the module `travel`)
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`trade-routes.md`](../specs/trade-routes.md) (REQ-TRADE-009…016) · #3453 ·
  #3456 · #3471 · p4kx-org/p4kx#1152 · p4kx-org/p4kx#1234

## Context

#2824 asks for a route duration from the ship's quantum drive and the loading time. Neither UEX nor
the game states travel times. Players measured a two-stage acceleration model of quantum travel in
4.10.0 from four drive fields the P4K archive holds. Spool, calibration, cooldown and obstruction
have inputs but no published combination rule; jump tunnels and take-off or landing have no model
(CIG names about three minutes per tunnel). Auto-loading follows one global game record (base time
plus seconds per box size); manual and loading-dock transfers have no model. The p4kx catalogue
exports the drive fields, starmap positions in metres, quantum-travel radii in metres by convention,
and the loading and fee records.

## Decision

1. We compute durations with **our own model**: straight-line distances between P4K starmap
   positions, UEX orbit distances as a daily-synced fallback, the **two-stage quantum model** of the
   effective drive, jump overheads from spool and cooldown plus a configured allowance, and
   obstruction routed over quantum-travel waypoints, on the path the ships fly fastest.
2. Where the game has no rule, a **configured constant** stands in: a crossing constant per
   jump tunnel, a stop overhead per stop kind that each member may override, a convoy surcharge,
   and per-box or per-transfer times for manual and loading-dock transfers.
3. **Estimate and mark:** a gap is filled by a substitute (a drive's size median, default loading
   values, an orbit distance) and the route and the affected leg or stop say so with the reason. A
   missing distance stays unknown and the time objectives skip that route.
4. **No in-game measurement** calibrates the model. The constants are configuration and are
   adjusted on members' feedback.

## Consequences

- Every route shows a duration with its breakdown, and the time objectives (profit per hour,
  fastest, a time limit) have something to optimise.
- The duration is an estimate, marked as one; errors in the constants shift all routes alike.
- A switch to CIG's dormant replacement quantum system is not detected automatically and reopens
  this decision.
- The P4K import has to read the quantum-travel radii and flags and the loading and fee records.

## Alternatives considered

- **No duration, profit only:** the time objectives and #2824's ask would be lost.
- **Distance as a proxy for time:** ignores drive differences, which are the point of the ask.
- **Measuring in game and fitting a model:** costly, per patch, and the results would still be
  constants; members' feedback adjusts the same constants.
- **UEX distances only:** whole Gm, no positions, no obstruction; kept as the fallback.
