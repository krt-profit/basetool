# ADR-0465 — The catalogue reaches exchange clients in a member and a public variant

- **Status:** Accepted
- **Date:** 2026-12-20
- **Deciders:** Repository owner (@greluc)
- **Related:** spec [`catalogue-exchange.md`](../specs/catalogue-exchange.md) (`REQ-CATX-*`) ·
  [`external-exchange.md`](../specs/external-exchange.md) (REQ-XCH-005, REQ-XCH-050) ·
  [ADR-0344](0344-game-texts-and-game-media-never-leave-the-basetool-to-third-parties.md) ·
  [ADR-0448](0448-the-p4k-import-stores-each-values-origin-bound-to-the-value-by-a-digest.md) ·
  [ADR-0466](0466-catalogue-domains-are-delivered-as-versioned-snapshots.md) · epic #2900 · #3106 ·
  #3073 · #3074 · #3080 · #3089 · #3098 · #3103 · #3109

## Context

Approved exchange clients (VerseKit first) want the Basetool's catalogue: items with stats, ships,
blueprints, contracts and the rest, corrected by the curators and by scmdb, so they no longer parse
game files and descriptions themselves. Some of it is safe for anyone to see; some comes from
encrypted archive entries, from the SC Wiki under its licence, or is a game text. The wayfinder
first chose members only (#3073), then no public query (#3087); the owner reversed both (#3106).

## Decision

1. **Two variants per catalogue domain.** `member` reaches a member's approved client over the
   exchange gateway (DPoP, member-bound device-grant token, a read scope per domain,
   `exchange.catalog.<domain>.read`, default deny). `public` is built beside it and served later on
   an anonymous public route (#3109, its own ADR), switched off by default. The owner exempted one
   domain: `shops` is member-only, with no public variant, page schema or route (REQ-CATX-027,
   #3103).
2. **`member` is a strict superset of `public`.**
   - `public` holds the green P4K values whose origin is `UNENCRYPTED` (ADR-0448), checked per
     value. A value with no attested origin — a UEX or SC Wiki value, or one another writer
     replaced — is not public.
   - `member` adds the values of origin `ENCRYPTED`, the SC Wiki values and the display names: the
     English `name` only, never `name_de`.
   - Neither ever carries UEX-only columns, bookkeeping, raw admin columns, evidence JSONs, other
     game texts or media.
3. **`public` rows are minimal.** A row is public only if it holds at least one public value. Rows
   an administrator hid, or the P4K review hid, are left out of `public`. `public` rows carry no
   `visibleInBasetool` and no `sources`; a row the P4K deleted keeps `retired`.
4. **Every value is the corrected value** in both variants; no raw-only variant exists. The
   correction marker is #3100. No corrections scope and no corrections consent line exist.
5. **One consent line for every catalogue scope** (`xchConsentCatalogRead`): the scopes differ only
   in which slice of the same reference data they open.
6. **Attribution travels with every entry point.**
   - P4K data is credited to Cloud Imperium Games with the CIG fan-content terms.
   - SC Wiki data is credited to the Star Citizen Wiki contributors under CC BY-NC-SA 4.0.
   - `public` lists only the P4K entry.
7. **The guards of ADR-0344 apply unchanged.** The field ratchet gains the origin axis and the
   classes `DISPLAY_NAME` and `CURATOR_TEXT`, both member-only. A contract test proves each
   `public` schema a strict subset of its `member` schema.

## Consequences

- A client keys rows by the Basetool id `bt` and the P4K `guid`; both variants share the key.
- Accepted residual risks:
  - a mixed column (P4K leads, UEX or the SC Wiki fill gaps) goes out on the member route as
    stored, so an occasional UEX gap-fill value reaches a member's client (#3089);
  - an approved client could pass the data on, which its terms forbid;
  - publishing structured facts of the game, which the CIG terms address; the owner accepted this
    with the public route (#3106).
- No client may be granted a catalogue scope before the limits of #3099 ship.

## Alternatives considered

- **Members only** (#3073): rejected by the owner, because VerseKit's users without an account
  would keep parsing the game themselves.
- **One public variant only:** encrypted-origin values and SC Wiki values could then never reach
  members.
- **A public P4K-only query with filters** (#3085): replaced by snapshots for both variants
  (ADR-0466), which leave no enumeration vector.
