# ADR-0451 — Ship types carry RSI identities from p4kx's curated sources

- **Status:** Accepted
- **Date:** 2026-12-13
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0420](0420-a-concept-ship-may-be-held-but-never-flown.md) (the concept-ship
  mark this dataset feeds) · [ADR-0446](0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md)
  (the reduced catalogue that carries both sources) ·
  [ADR-0392](0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md) (the ship twins) · spec
  [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (`REQ-P4K-087`, `REQ-P4K-081`, `REQ-P4K-053`) ·
  [`external-exchange.md`](../specs/external-exchange.md) (`REQ-XCH-012`) · issue #3729

## Context

A member's pledges include ships players cannot fly yet. The Basetool marks such a ship type as a
concept ship (ADR-0420), but until now only the loaner matrix and the administrator's override could
mark one, and nothing tied a ship type to RSI's own identity of the ship. The game files name a
ship by its P4K GUID; RSI's store names it by an RSI ship id, a store slug and a store name, and a
concept ship has no record in the game files at all.

p4kx 0.5.1 ships two curated sources about RSI's store beside the game data, both in the reduced
catalogue: `shipStoreSlugs`, which binds a game ship's GUID to its RSI ship id, slug and store name,
and `shipStorePledges`, the reviewed dataset of the ships RSI sells that are not flight ready, each
with its production stage and the dataset's snapshot stamp. Both are curated by hand, not extracted,
so they can be wrong in ways the game data cannot: a ship listed twice, a ship that became flight
ready, an entry that names a store name a second type also carries.

## Decision

1. **A ship type carries RSI identities.** `ship_type_rsi_identity` holds any number per type, the
   RSI ship id unique across all types, with its slug, store name and source. The identity is the
   key every later step matches by; it survives a merge (moved to the survivor) and is never
   deleted by an import, because a type's RSI identity does not end when a dataset stops listing it.
2. **The pledge dataset marks concept ships through the one concept rule.** A listed type is a
   concept ship under the *Automatic* override with or without a GUID, and carries RSI's stage for
   its chip. The mark is a restricted-write column written by one bulk statement, moved through the
   same pending-mark settlement as a GUID's (`P4kConceptMarks`), so the hangar consequences, the
   loaner grants and the audit event follow without a second path.
3. **Matching is by identity first, names last, and never guesses.** An entry finds its type by a
   stored RSI ship id, then the UEX store slug, then the store name; several rows, a row holding a
   playable ship's GUID and a retired row go to review instead of being marked, and an entry creates
   a type only behind the "create items and ships" tick and with a manufacturer its code names.
4. **Only a present and complete dataset removes a mark**, and a mass guard holds the dataset part
   as a whole when it would remove more than half of the marks in force or newly mark more than five
   types holding a GUID. A curated dataset that shrank by mistake cannot strip the catalogue's
   concept ships in one run; the admin's existing override releases it, audited.
5. **The identities serve the neighbouring matches.** The UEX vehicle sync, the P4K ship matching,
   the ship-twin merge, the loaner matrix's proposals and the Exchange's `SHIP_TYPE` reference
   (`rsiName`) each gain one step by the identity, placed after their exact keys and before their
   name steps.

## Consequences

- A concept ship the game files do not list can exist in the catalogue, be held in a hangar and
  get its stage chip, and it takes its GUID once p4kx binds the ship.
- A wrong curated entry surfaces as a review case or a held run, not as a silent mark. The held run
  raises `P4kPledgeDatasetHeld`.
- An Exchange client can name a concept ship by its RSI store name.
- The identities are a second key space beside the P4K GUID; a client never sees an RSI ship id.

## Alternatives considered

- **Store the stage and slug as columns on `ship_type`.** Rejected: a type can stand for several
  RSI ship ids (editions, re-listings), and a merge must move all of them.
- **Remove marks on any dataset.** Rejected: a partial export or a dataset that lost rows would
  unmark concept ships in one run, moving their loaner grants and their chips (REQ-P4K-081).
- **Match by store name only.** Rejected: store names repeat across editions and manufacturers; the
  RSI ship id and the slug are the stable keys.
