# ADR-0464 — Values by crafting quality follow the p4kx formula contract

- **Status:** Accepted · decision 5 replaced by [ADR-0493](0493-the-calculator-shows-evidenced-values-and-p4kx-owns-every-formula.md)
- **Date:** 2026-12-19
- **Deciders:** @greluc. He chose that the Basetool computes values by quality itself, by the
  shared contract, and does not take computed values from p4kx (#4127).
- **Related:** spec [`personal-inventory-blueprints.md`](../specs/personal-inventory-blueprints.md)
  (REQ-INV-074, REQ-INV-075, REQ-INV-009) · spec [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (REQ-P4K-027,
  REQ-P4K-030) · ADR-0449 · p4kx `docs/catalog-combat-quality.md` (`formulaVersion` 1, p4kx
  ADR-0388)

## Context

A crafted item's value depends on the quality of the ingredient at every recipe position. Several
positions can change the same value. `BlueprintModifierMath` evaluates one modifier at one quality
and does not say how several combine. VerseKit shows the same items, and members compare the two
tools. Each tool used to guess the combination its own way, so the two could disagree.

p4kx publishes a formula contract: `docs/catalog-combat-quality.md`, `formulaVersion` 1. It gives
the quality key, how a range is evaluated, the rules for combining values, the outcome when no
value exists, and conformance vectors. VerseKit agreed to compute by it. REQ-P4K-027 stores the
recipe position the key needs.

## Decision

1. **The Basetool computes values by quality itself, by formula version 1.** p4kx provides the
   inputs and the contract, not the computed values. The module `blueprint.internal.quality` is
   the one place that implements the formula:
   - `QualityFormula` evaluates a tier whose branch is chosen (`QualityRecipe`) at the chosen
     qualities and returns either a rejection or one adjustment per target;
   - `NominalProjectile` derives alpha, damage per second and flight distance from the adjusted
     inputs.
2. **What the contract fixes is not changed here:**
   - Quality entries: an omitted quality is 500 per active position. Q500 is evaluated like any
     other quality; it is not the factory value.
   - Range evaluation: the first segment whose upper bound reaches the quality is used, else the
     last readable one. A step takes its start value. A linear segment and the band clamp `t`.
   - Factors combine as `1 + Σ(v − 1)`.
   - Summands are each rounded half to even and then summed exactly as integers.
   - Contributions are visited in depth-first cost order, and modifiers in authored order.
   - Arithmetic is plain binary64.
   - Outcomes are kept: no value is silently replaced.
3. **Authored endpoints are recovered.** The reduced catalogue writes a binary32 endpoint as its
   shortest decimal. A fractional endpoint is therefore narrowed to binary32 again; an integral
   endpoint is an exact authored integer and stays as it is.
4. **The vectors are the test.** The p4kx vectors are vendored unchanged. A parity test runs every
   part of every case. A new formula version gets a new ADR, new vectors and its own module
   version; it does not replace version 1 silently.
5. **Not covered:** a ship loadout's sums per control group are not computed. The Basetool has no
   loadout view yet.

## Consequences

- The Basetool and VerseKit show the same value for the same build, positions and qualities.
- A change of formula is a change of contract. It shows as a failing parity test once new vectors
  are vendored.
- `BlueprintModifierMath` keeps evaluating one modifier for the craftability floor (REQ-INV-048).
  Its range evaluation matches the contract; combining values is not its job.

## Alternatives considered

- **Take computed values from p4kx.** p4kx would have to compute every combination of qualities
  and branches. That is not a dataset, and the recipe view's slider needs values for qualities no
  export lists.
- **Keep the Basetool's own combination.** The two tools would disagree, and members would have no
  way to tell which one is right.

## Amendment 1 — The recipe view asks the backend

The recipe view (REQ-INV-075) shows the combined values by asking the backend for them at its
branch and qualities, instead of carrying a JavaScript copy of the formula.

- **One implementation.** The formula exists once, in `blueprint.internal.quality`, and the p4kx
  vectors pin it. A frontend copy would need the same vectors, a second parity harness and every
  change twice.
- **Cost.** One small read per slider pause (150 ms of rest), which the view drops when a later
  request overtook it. The per-group chips keep their local change while the request runs.
- **Weapon projection.** `NominalProjectile` lives in `catalogue.api`; the fire-mode base values of
  REQ-P4K-030 and the recipe view's values derive alpha and DPS through it, so the projection rule
  exists once as well.
