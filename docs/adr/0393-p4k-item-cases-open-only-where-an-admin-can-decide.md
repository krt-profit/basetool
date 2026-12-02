# ADR-0393 — P4K item cases open only where an admin can decide something

- **Status:** Accepted
- **Date:** 2026-11-17
- **Deciders:** @greluc
- **Related:** spec [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (REQ-P4K-007, REQ-P4K-009,
  REQ-P4K-016, REQ-P4K-054) · [ADR-0335](0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) ·
  [ADR-0392](0392-the-p4k-import-resolves-ship-identity-conflicts-itself.md)

## Context

After the 4.10.2 APPLY, 1,836 item cases were open: 1,424 `GUID_CONFLICT` and 412
`SEEDED_NOT_CREATABLE`. Checked against the LIVE 4.10.200 catalogue:

- 1,381 conflicts came from 14 rows an earlier seeding created for one non-player record each
  ("Door Control", "Door", "Corpse", "Standard Container" …). Every other record of that name found
  the row in the name step and became a conflict, although the row holds its own listed GUID and can
  never be theirs.
- 22 were copies of a stored item (`_tow`, `_ai_exclusive`, `_LowPoly`, `invisible_…`) whose name
  step hit the item's own row.
- Item cases were never closed by a run, unlike ship, starmap and shop cases, so a case stayed open
  after its cause was gone.
- With "create new items and ships" ticked, the seeding rule would open `UNCLEAR_PLAYABILITY` for
  about 8,700 unmatched `special` records. None of them has a usable name, and nothing an admin could
  decide turns them into an item.

The owner decided on 2026-11-17 that the import opens no case where the game offers nothing to
decide: a record without a name, or one no player can obtain.

## Decision

1. **A row holding another listed item is no candidate (REQ-P4K-054).** The class-name and name steps
   skip a stored item that holds the GUID of another item the catalogue lists. When the two records
   share name, type, sub-type and size, the row covers the record (`COVERED`, no row, no case);
   otherwise the record is unmatched and the seeding rule applies. The matcher gains a per-kind
   candidate predicate; ships, manufacturers and the other kinds keep considering every row.
2. **Item cases settle themselves (REQ-P4K-016).** After the item pass an APPLY closes the open item
   cases of the reasons `GUID_CONFLICT`, `SEEDED_NOT_CREATABLE` and `UNCLEAR_PLAYABILITY` that the run
   no longer raises and reopens the ones it raises again, the way ship cases settle; a partial items
   kind settles only the GUIDs it lists, and an admin decision is never touched. A conflict the SC
   Wiki / UEX duplicate merge raises outside a run reopens on its next refusal.
3. **Unclear items need evidence (REQ-P4K-009).** A `special`, `null` or unknown item goes to review
   only when a shop's item list names it or a blueprint produces it; otherwise it is only counted. An
   item without a usable name — placeholders such as `PH - …` and `PLACEHOLDER - …` included — is
   never created and never reviewed. Ships keep their rule.

## Consequences

- The 1,381 + 22 conflicts close with the next APPLY and do not come back with new namesakes; the
  412 seeded rows stay cases until a later rule decides them.
- A ticked "create new items and ships" run reviews only the few unclear items a player can obtain.
- Covered copies show in the change report as `COVERED`; they no longer reach the review list.
- A Wiki-raised conflict can close at an APPLY and reopen at the next Wiki sync, so it is visible
  again within a day.

## Amendment — an item's identity follows its own facts (REQ-P4K-055)

35 further conflicts came from rows stamped with a GUID their own facts do not describe: 14 rows
whose SC Wiki UUID and class name name the base record while the row holds a same-name copy's GUID
(the run's 14 `IDENTITY_MISMATCH` rows), 7 rows holding a GUID the catalogue no longer lists while
their SC Wiki UUID names a listed record, and 14 seeded rows whose class name names another record.

A stored item now belongs to the record its SC Wiki UUID, else its unique class name, names — when
no stored item holds that GUID and the facts do not also name the GUID the row holds. The matcher
asks the kind's rules for that GUID (`P4kMatchRules.followedGuid`): the held GUID no longer finds
the row, and the named record takes it, reported as `CHANGED p4k_uuid`. This is the item form of
ADR-0379's "identity follows the GUID the Wiki names"; ships keep their own moves (REQ-P4K-051).

## Amendment — unreferenced seeded junk hides itself (REQ-P4K-056)

The 412 `SEEDED_NOT_CREATABLE` item cases are rows an earlier seeding created for records that are
now `null` (371) or `mission` (41): world objects (consoles, elevator controls, screens), loadout
parts, turret parts, character appearance. Only two of their records are obtainable by the
catalogue's facts. The owner decided on 2026-11-17 that unused leftovers hide themselves.

A seeded item whose record the seeding rule would only count, and that no member row references,
is hidden before matching, the item form of REQ-P4K-052; a referenced one stays a case. The member
modules answer through a new observer SPI, `GameItemReferenceParticipant`, which the six modules
holding member item references implement next to their `GameItemReassignmentParticipant`. The SC
exchange journal is not asked: a hidden item still resolves by id, so hiding breaks no journal
entry.

## Amendment — an item every source dropped leaves the pickers (REQ-P4K-057)

597 visible items had no P4K GUID, a Wiki deletion stamp and no live UEX id: 528 ship records an
older Wiki served as items and 69 debris and AI templates. The pickers offered them beside the real
ship names. Such an item is now not selectable, the same way a retired one is not, and selectable
again once a source lists it.

## Amendment — an item UEX lists twice keeps one row (REQ-DATA-044)

Production held 995 `UEX_ONLY` items; 301 visible ones stood beside the game row of the same item
because UEX lists the item twice: one listing sits on the game row, the second created a row of its
own. Members saw both, and the SC Wiki item sync reported about 88 `MULTI_MATCH_AMBIGUOUS`
events a day for them. The uuid-less merge of REQ-DATA-034 never took them, since their game row
already holds a UEX listing. The owner decided on 2026-11-17 that such double listings merge
automatically into the row holding the game identity, the way REQ-DATA-043 keeps one ship.

After every complete UEX item fetch the UEX item sync merges such a twin into the game row its
listing's game UUID names (only a row of the same name; a UUID on a row of another name merges
nothing), else into the single visible game row carrying its name, else into the `_GS` row of a
`<class>` / `<class>_GS` pair of that name. References and the twin's other prices move to the game
row, which keeps its own listing and its own price at a shared terminal. The twin's UEX item id
stays on the redirect, so the UEX item sync never creates the row again and the item-price sync
reads its prices for the game row. Every merge is audited as `CATALOGUE_ITEM_MERGED`.

A twin whose game row's own listing left UEX while the twin's listing stays is not merged by a
name rule; with a game UUID its listing takes the row over instead.

## Amendment — a game row without a live UEX listing takes the twin's over (REQ-DATA-044)

The twin merge above only took twins beside a game row that held a live UEX listing of its own.
Production held two more kinds of twin on 2026-12-02, both live duplicates of their game row: 65
twins whose game row held no UEX item id, since the item's only UEX listing had sat on a `UEX_ONLY`
row since before the P4K import (for example the CF-557 Galdereen Repeater), and 78 twins whose
game row held a UEX item id UEX had deleted while it re-listed the item under a new id without a
game UUID. The pickers offered both rows, member stock could land on either, UEX prices went to the
twin, and the Exchange resolver answered the item's name `ambiguous`. Ranking the twin lower in the
resolver was rejected, since it hides a live duplicate and leaves a member's stock split.

The owner decided on 2026-12-02 that such a twin merges too, under the same three rules and only on
a single candidate: a game row holding no UEX item id, or one the complete fetch no longer lists,
takes the twin's listing over, as the uuid-less merge of REQ-DATA-034 does, keeps the newer price
at a terminal both rows list, and leaves its former UEX item id on the redirect, so that listing
never creates a row either. This replaces the sentence above that refused the name rules for a
game row whose listing left UEX. A game row takes a listing over only from the one twin of a fetch
that names it; when several twins name it, none of them merges. The rules stay as strict as
before: a name rule still needs agreeing kind and manufacturer, so a twin whose UEX manufacturer
differs from the game row's (the Delphi RS-30: UEX says Roberts Space Industries, the game row
carries the placeholder manufacturer "Unknown") stays apart.

## Amendment — a twin whose listing UEX deleted merges by name (REQ-DATA-044)

The merge needs the twin's listing in the fetch, so a `UEX_ONLY` row whose only listing UEX had
deleted stayed beside its game row: PPB-116 "Pepperbox" on 2026-12-02, its old row holding the
deleted UEX id 4495 beside the game row holding the live id 5138, and six more such rows. The
owner decided on 2026-12-02 that such an unlisted twin merges into the game row of its name, and
that one without such a game row counts as sourceless (REQ-P4K-057).

An unlisted twin merges by the two name rules only, by its stored UEX name, with the same check of
kind and manufacturer; without a listing it has no game UUID and nothing to hand over, so the game
row keeps its own listing, live or not, and the twin's dead UEX id stays on the redirect. A later
re-listing of that id then writes nothing and its prices go to the game row, as for any merged id.
