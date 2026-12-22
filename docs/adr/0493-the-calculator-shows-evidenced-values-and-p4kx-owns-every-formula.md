# ADR-0493 — The calculator shows evidenced values and p4kx owns every formula

- **Status:** Accepted (specified, not implemented) · replaces decision 5 of
  [ADR-0464](0464-values-by-crafting-quality-follow-the-p4kx-formula-contract.md)
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`loadout-calculator.md`](../specs/loadout-calculator.md) (REQ-LCALC-001,
  REQ-LCALC-002, REQ-LCALC-007) · [ADR-0490](0490-the-loadout-module-owns-the-loadouts-of-hangar-ships.md) ·
  ADR-0471 · #4319 · #4324 · #4325 · #4316

## Context

Loadouts get a calculator. The research (#4319) found that p4kx's formula version 1 covers three
results for a ship: alpha, nominal DPS and installed shield capacity. Other values are stored in the
game files and can be shown as they are. For sustained DPS, power distribution, ship signatures and
damage after armour no evidenced rule was found.

VerseKit plans the same for the same ships. ADR-0464 made p4kx's contract the common ground for
crafting quality, and left out the sums of a ship.

## Decision

1. **A value is evidenced, estimated or not shown.** A stored value, or a sum whose name says exactly
   what it adds, is shown plainly. A formula that predicts behaviour is shown with a mark and its
   assumption. What has no written rule is not shown.
2. **Every formula stands in p4kx's versioned contract,** estimates included, with its level of
   evidence and conformance vectors. The Basetool implements the contract and holds no formula or
   correction factor of its own. The travel-time model of ADR-0471 stays where it is.
3. **The sums of a ship's loadout are computed,** by that contract. This replaces decision 5 of
   ADR-0464. The preset of the weapon groups is part of the contract too.
4. **An estimate needs measurements first:** at least three ships, as cases beside the contract. Two
   assumptions already in use are marked instead: the effect of quality on the fire rate of ship
   weapons, and the damage-type names of the shield ranges.
5. **The backend computes on request and stores no result.** The editor sends its state; every other
   surface uses the same service.
6. **Reports from members can mark a value as disputed, never change it.**

## Consequences

- The Basetool and VerseKit show the same number once both follow the same formula version.
- The first release waits for p4kx's formula version 2 and a wider reduced catalogue.
- Members do not find some values that other calculators show. The calculator does not say why a value
  is absent; the spec lists what is left out.
- A new Build or formula version needs no recalculation, since nothing is stored.
- Every change in the editor costs a request. The target of 300 ms is not measured yet.

## Alternatives considered

- **Take over the rules of a community tool:** the one whose code was read gives no source for them. We
  could not tell members whether a number is right.
- **Show every value with a mark:** a page of estimates looks as precise as one of facts.
- **Formulas in the Basetool:** the two tools would drift apart, as they did before ADR-0464.
- **Compute in the browser:** a second implementation of the contract to keep in step, which
  ADR-0464, Amendment 1 already turned down for the recipe view.
- **Store the results with the loadout:** they would be outdated with each Build and formula version.
