# ADR-0420 — A concept ship may be held but never flown

- **Status:** Accepted — **amends [ADR-0404](0404-only-a-ship-type-the-game-files-list-is-offered-and-set-anew.md)**
  (a member may also hold a concept ship; the offered types exclude concept ships) and **amends
  [ADR-0295](0295-a-hangar-import-matches-ships-by-pledge-and-keeps-pledge-data-private.md)**
  (no production status per ship). Implementation pending in part: the mark, its override, the
  type status, the holdable rule, the hangar writes, the Exchange's ship change sets and the drop
  of the per-ship production status are built; the mission, matrix and dataset parts land with the
  slices that build them.
- **Date:** 2026-11-25
- **Deciders:** @greluc
- **Related:** REQ-P4K-080 · REQ-P4K-081 · REQ-HANGAR-015 · REQ-HANGAR-017 · ADR-0404 · ADR-0295 ·
  `catalogue.api.ConceptShips` · `catalogue.api.OfferedShipTypes` · `catalogue.api.ShipTypeStatus`

## Context

ADR-0404 offers a ship type only when it holds a P4K GUID and is neither hidden nor retired, and
refuses every write that sets another type anew. That takes the ships RSI sells but no player can
fly, the concept ships, out of every hangar write, although members own them as pledges and the
loaner matrix grants loaners for them.

"Not flight ready" and "not in the game files" are two different sets. RSI lists the Javelin as in
concept while the game files hold a ship record for it (p4kx classifies it `special`), so ADR-0404
offers it and a member can assign one to a mission. Hull D, Hull E, Kraken and the other concept
ships hold no GUID. The stale second rows of game ships, the editions of game ships and the modules
hold no GUID either and are no concept ships.

No game file carries RSI's production status. p4kx publishes it as a curated dataset of
non-flight-ready pledges, which an import of p4kx 0.5.0 reads. The RSI loaner matrix names the
ships that grant loaners, by free-text name without a manufacturer. UEX's `is_concept` flag is a
community flag that lags game builds.

## Decision

1. **A concept ship is a ship type RSI lists as not flight ready for players** (in concept or in
   production), whether or not the game files hold a record for it. An edition of a concept ship
   is a concept ship.
2. **Three sources mark it, behind one rule in `catalogue`** (`ConceptShips`): p4kx's
   non-flight-ready dataset; the loaner matrix, for a type that grants loaners and holds no P4K
   GUID; and the administrator's override. The override has three states: *Automatic* (the
   sources decide), *Concept ship* (forced, also with a GUID) and *Flight ready* (never a concept
   ship). It takes the permission of the hide toggle (`ADMIN`) and carries an optimistic counter of
   its own. No member and no client writes the mark.
3. **Holdable means offered or a concept ship.** A type is *offered* when it holds a P4K GUID, is
   neither hidden nor retired and is no concept ship; a member may hold a ship of an offered type
   or of a concept ship that is not hidden (`OfferedShipTypes#isHoldable`).
4. **A ship of a concept type is always `PLEDGE`.** The type rule sets or requires the origin; the
   origin is not locked, so it is editable again once the type is flight ready.
5. **Missions, mission templates and the profit calculation refuse a concept type**, as a type
   and as a ship. A concept ship is held, never flown.
6. **The per-ship production status of the hangar import goes.** The type's status (`ShipTypeStatus`,
   shown as the type chip) replaces it: the import no longer reads the JSON's `status`, and the
   column `ship.production_status` is dropped in one step with its last reader, after a read-only
   query of the override candidates it holds.
7. **A catalogue file never marks a `player` record a concept ship.** A dataset entry that names a
   ship the game files list as playable goes to the P4K review instead.
8. **UEX's `is_concept` still decides nothing.**

The override's columns are never written by the entity mapping; one conditional statement changes
the override and bumps its counter, so no sync's write of the row can carry a stale override back
and no override change bumps the row version the syncs check.

## Consequences

- The Javelin leaves the pickers once an administrator sets the override *Concept ship*; until
  the dataset slice that override is the only way to mark a type that holds a GUID.
- Every surface reads one status per type: flight ready, concept ship (with RSI's status in
  concept or in production once the dataset is read) or not in the game.
- The P4K import report and the matrix sync report list every override that contradicts their
  result, and the gauge `basetool_catalogue_concept_overrides_contradicted` counts them, without
  an alert: an override is a deliberate decision.
- A type that stops being a concept ship needs no action: its ships become ordinary ships and
  missions offer them again.
- Every hangar write, the hangar import included, sets a holdable type and stores a concept
  type's ship as `PLEDGE` without a fitted mark; the mission writes keep "offered". The Exchange's
  ship change sets take a holdable type too and refuse the others per op with
  `SHIP_TYPE_NOT_HOLDABLE`, and another origin than `PLEDGE` for a concept type with
  `ORIGIN_SET_BY_TYPE` (REQ-XCH-017).

## Alternatives considered

- **"Not in the game" as "no P4K GUID".** Rejected: it keeps the Javelin in missions and needs a
  separate exclusion of the stale twins, editions and modules.
- **UEX's `is_concept` or the SC Wiki ship matrix as a source.** Rejected: community flags that lag
  the builds; ADR-0404 already rejected `is_concept`.
- **An admin-only mark.** Rejected: the matrix and the dataset already know most concept ships, and
  an admin would have to keep them by hand.
- **The intersection of p4kx and the matrix, or p4kx alone.** Rejected: the matrix covers types
  the dataset has not reached, and p4kx is not available before its 0.5.0 import.
- **No override, or a one-way override.** Rejected: the sources can be wrong in both directions,
  the Javelin before the dataset among them.
- **`originLocked` for concept ships, or `UNKNOWN` as their origin.** Rejected: the origin would
  stay locked after the type turns flight ready, and the patch wipe would delete an `UNKNOWN`
  pledge.
- **Keeping the per-ship production status beside the type mark.** Rejected: two marks that can
  disagree.
