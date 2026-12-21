# ADR-0468 — Members get the English display names of contracts and factions

- **Status:** Accepted
- **Date:** 2026-12-21
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`catalogue-exchange.md`](../specs/catalogue-exchange.md) (REQ-CATX-013,
  REQ-CATX-021, REQ-CATX-022, REQ-CATX-023, REQ-CATX-024, REQ-CATX-026) ·
  [`external-exchange.md`](../specs/external-exchange.md) (REQ-XCH-050) ·
  [ADR-0344](0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md) ·
  [ADR-0465](0465-the-catalogue-reaches-clients-in-a-member-and-a-public-variant.md) · #3104 ·
  #3101 · #3103

## Context

The game texts of the archive (`@GameText`) never reach a third party (REQ-XCH-050,
REQ-CATX-013, ADR-0344); ArchUnit holds every catalogue reader of the exchange to that. Items,
blueprints and commodities still have names on the exchange, because their names come from UEX
and the Star Citizen Wiki, not from the archive's texts. Contracts and reputation records have no
such source: their title, contractor, mission type, place names and the names of factions,
scopes, standings, perks and game factions exist only as game texts. Without them a member client
shows GUIDs and record names. A ship type's role and career, e.g. `Light Freight` and
`Transporter`, are localised game texts of the same kind, and so is a starmap object's name, e.g.
`Port Olisar`.

## Decision

1. **Members get English display names of the catalogue domains `contracts`,
   `contract-scenarios`, `factions`, `ships` and `starmap`; nothing else.** In the member variant:
   - a contract carries its title, contractor and mission type, and each place its name;
   - a faction reputation, each scope and standing, each perk and each game faction carries its
     name;
   - a ship type carries its English role and career;
   - a starmap object carries its English name.

   The domain `shops` needs no exception: a shop's names are names of containers and entities,
   not game texts.

   German texts, descriptions and every other game text stay out. The public variant never
   carries a display name, role or career.
2. **One seam.** `catalogue.api.CatalogueDisplayNameReader` reads the names keyed by P4K GUID,
   the starmap object names among them, and the ship roles and careers keyed by the ship type's
   Basetool id.
   Its implementation `CatalogueDisplayNameReaderService` is the only class that may read a game
   text for the exchange. ArchUnit exempts exactly that class from the game-text rule, and only for
   the getters of the fields `name`, `title`, `contractor`, `missionType`, `role` and `career`.
   A ship type's `role` and `career` carry `@GameText`, so every other catalogue reader of the
   exchange is refused them. A read of a description or a German text there still fails the build.
3. **The field ratchet marks every name, role and career `DISPLAY_NAME`, member only.** A public
   leaf can never be a display name.
4. **Attribution and privacy are unchanged.** The P4K attribution already covers the archive's
   display names; the names are game data, not personal data.

## Consequences

- Member clients can show contracts, reputations, ship roles and starmap objects by name without
  their own copy of the archive.
- The exemption is one class wide. A further game text on the exchange needs a new decision.
- ArchUnit sees getter calls, not method references: the record accessors of places and perks
  are passed as method references and rest on review of that one class.

## Alternatives considered

- **No names:** members would see GUIDs and record names only; rejected by the owner.
- **Names in the public variant too:** a third party would receive game texts; rejected.
- **Exempting the existing readers:** every catalogue reader could then read any game text;
  rejected for one narrow seam.
