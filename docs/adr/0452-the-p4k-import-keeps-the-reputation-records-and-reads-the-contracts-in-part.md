# ADR-0452 — The P4K import keeps the reputation records and reads the contracts in part

- **Status:** Accepted
- **Date:** 2026-12-14
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0446](0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md)
  (the reduced catalogue and its held limit) ·
  [ADR-0344](0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md) (game texts) · spec
  [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (`REQ-P4K-089`, `REQ-P4K-090`, `REQ-P4K-002`, `REQ-P4K-033`) ·
  issues #3096, #3601

## Context

Members are to record their standing with the game's factions (#3601), picked from the game's own
ladders rather than typed. The reduced catalogue of p4kx 0.5.1 carries the reputation system in
four datasets: the standings, the scopes with their ladders, the contexts that name the scopes a
faction is shown with, and the faction reputations. No other source of the Basetool lists these
records, and their display names are game texts.

A context does not name every scope the game ranks a faction in. The United Wayfarers Club and
Rayari have a context without scopes, yet the game shows their `FactionReputation` ladder, because
their contracts grant reputation in it; the Civilian Defense Force has neither. The only source of
these scopes is `projections.contracts`, the largest dataset the import would read: 42.6 MB of the
555 MB LIVE export, against a held limit of 256 MB whose datasets already span about 170 MB.

## Decision

1. **The reputation records are P4K-only rows keyed by their GUID.** Four tables hold the
   standings, scopes, contexts and faction reputations; their links are stored as row ids, compared
   by the GUID they name, and a link to a record the catalogue does not list is left out. The
   display names and perk texts carry `@GameText`. The game's factions and the perk lists of
   the faction reputations are rows of the same kind (REQ-P4K-090); a faction's display name
   is a public name of the game, a perk's display name and description are game texts.
2. **A faction keeps the scopes its released contracts grant.** The import stores, per faction
   reputation, the scopes of every reputation gain of a contract none of whose release flags is
   set. They count as stated only while the contracts are complete; otherwise the stored ones stay.
3. **The reader reads a dataset in part.** A part names the fields it keeps of each row of such a
   dataset; the reader builds only those fields, counts only their bytes against the held limit,
   and skips the rest of the row unread. The upload gate counts them the same way. Of the
   contracts it keeps the reputation gains and the four release flags: 3.0 MB of 42.6 MB.

## Consequences

- The import does not hold the contracts: the held limit keeps its headroom, and a skipped field
  of any size costs no heap.
- The scopes a member may pick for a faction follow the game data without a hand-kept list; a
  contract the game stops offering takes its scopes along at the next complete APPLY.
- A dataset read in part has no row limit of its own: a kept field is bounded by the held limit
  alone, as a held dataset is.
- The contracts themselves stay unimported (#3104, #3097); their other fields are skipped.
