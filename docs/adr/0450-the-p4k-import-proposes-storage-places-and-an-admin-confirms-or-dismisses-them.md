# ADR-0450 — The P4K import proposes storage places, and an admin confirms or dismisses them

- **Status:** Accepted — Amendment 1 puts a place whose player storage is gone up for review;
  Amendment 2 proposes storage the game hides in the starmap and drops storage inside storage;
  Amendment 3 gives a place whose object left the game a reason of its own;
  [ADR-0480](0480-a-storage-place-and-its-starmap-object-share-one-id.md) proposes UEX cities and
  stations as well
- **Date:** 2026-12-13
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0345](0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) (the
  starmap tree and the storage place on a node) ·
  [ADR-0446](0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md) (the reduced
  catalogue that carries the registrations) · spec [`p4k-catalogue.md`](../specs/p4k-catalogue.md)
  (`REQ-P4K-036`, `REQ-P4K-083`, `REQ-P4K-086`) · issue #4020

## Context

The import stores the player storage the game registers for a starmap object (REQ-P4K-083). Most
of the places where a member can keep goods are such registrations, yet an admin had to find each
object on the starmap page and create its storage place by hand. Creating the places in the import
would be quicker, but a storage place carries a curated name that reaches the exchange
(REQ-P4K-037), and the game registers storage that is no place a member would book onto: storage
hidden from players, impounds, and objects whose storage another object holds through a redirect.

## Decision

1. **The import proposes, it never creates.** REQ-P4K-036 stays: no import creates a `location`
   row. The admin starmap page lists each visible object whose own registration players see and
   that holds no impounded goods, that uses no other object's storage and carries no storage place,
   to which no city or space station links, and that no admin dismissed.
2. **The list is computed, not stored.** The proposals are a query over the stored registrations,
   the storage places, the city and station links and the dismissals, filtered by the visibility
   rule (REQ-P4K-038). A later APPLY that drops or changes a registration drops or changes the
   proposal with no step of its own, and a confirmed place stays, because the import never deletes
   a `location`.
3. **A redirect proposes its target only.** The object that holds the storage is proposed through
   its own registration and names the objects that use it; an object whose storage another holds
   is never proposed.
4. **Confirming is the existing create.** An admin confirms a proposal through the storage-place
   dialog of REQ-P4K-036 and types the curated name; no P4K text becomes `location.name`.
5. **A dismissal is final.** A dismissal is one row in `starmap_storage_proposal_dismissal`,
   deleted only with its object, and audited `CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED`. There is
   no restore; an admin who changes their mind creates the place from the object list.
6. **The proposals stay off the review queue.** A proposal is no import conflict, so it opens no
   review case; the queue keeps the cases an import cannot settle.

## Consequences

- An admin sees the storage the game offers without searching the object list, and no unnamed or
  unwanted place appears in a member's location picker.
- A dismissed object needs the object list to become a storage place later.
- The gauge `basetool_catalogue_storage_place_proposals_open` shows how many proposals wait.
- A place whose registration the game later drops stays a place; flagging it for review is a change
  of its own.

## Amendment 1 (2026-12-13) — a place whose player storage is gone becomes a review case

An APPLY that states the registrations completely checks every offered storage place against the
starmap object it sits on, its own or through its city's or space station's link, and opens one
review case `STORAGE_REGISTRATION_GONE` for an object that no longer offers player storage: one a
complete starmap catalogue no longer lists, one with neither a registration of its own nor a
redirect, or one whose registration is hidden from players or holds impounded goods
(REQ-P4K-088).

1. **Cities and stations are checked too.** In the LIVE catalogue of p4kx 0.5.1 every UEX city and
   57 of the 59 live UEX space stations match a starmap object with a registration of its own; the
   other two are asteroid bases the linker never links. Checking only the places an admin created
   on a node would let a city or station whose storage the game drops pass unnoticed.
2. **Unusable counts as gone.** A registration hidden from players or holding impounded goods is no
   storage a member can use; the same rule keeps such an object out of the proposals.
3. **Hide hides the places, not the object.** The case's row is the object, but its hide sets
   „In Auswahllisten ausblenden" on the places and leaves the object's tree position and links.
   Keep leaves the places offered, and like every admin decision on a case it is never reopened.
4. **The run settles the case.** It closes once the storage is back or no offered place sits on
   the object and reopens when the loss returns, like the link cases. Decision 6 stands: the case
   is an import finding about an existing place, not a proposal.

The queue gains at most one case per object; against the LIVE catalogue of this decision that is
INS Jericho, whose storage the game hides from players, if a place sits on it.

## Amendment 2 (2026-12-19) — hidden storage is proposed, nested storage is not

Against LIVE 4.10.201 the visibility rule kept 544 registrations that players see out of the
proposals. 213 of them have a position in a live star system and are only flagged
`hideInStarmap`: 120 Onyx facilities on the moons of Stanton, 40 placed copies of the QV Extraction
Station in Nyx, and 53 clinics, hospitals, contested zones and the Vision Center, each inside a
rest stop, station or city that has player storage of its own and is a storage place already. The
VerseKit bot books goods at the Onyx facilities, and those posts find no storage place.

1. **Hidden in the starmap is no reason to withhold a proposal.** An object the game hides in the
   starmap is proposed under the same conditions as a visible one when it has a position in a live
   star system, is not retired and carries no admin override. An admin's hidden override still
   withholds it. The row says „in der Sternenkarte versteckt".
2. **Storage inside storage is never proposed.** An object below another object with a
   registration of its own, at any depth, is not proposed, visible or hidden; its storage belongs
   to the enclosing place. The rule reads only the game's data, and against this catalogue it
   removes none of the visible proposals.
3. **Confirming keeps the object hidden.** A storage place may sit on a hidden object only while
   the object carries an open proposal (REQ-P4K-036); confirming sets no visibility override, so
   the starmap keeps showing what the game shows, and a later patch that places or unhides the
   object needs no admin step.

Against the catalogue of this decision the list grows by 160 proposals. The 40 QV Extraction
copies share one game name, so an admin names each one or dismisses it. The alternative, an admin
override to visible on each object, would have needed 160 audited writes before the first
confirmation and would outlive the patch that set the flag.

## Amendment 3 (2026-12-26) — an object that left the game is a finding of its own

Amendment 1 opened one case for an object without player storage and for one that left the game. A place
an admin confirmed without player storage gets that case at once, and the admin keeps it. When its object
later left the game, the kept case covered that as well, and nobody learned of it.

The loss of the object therefore has its own reason, `STORAGE_PLACE_OBJECT_GONE`, beside
`STORAGE_REGISTRATION_GONE` for an object the game still has. Each is settled and kept on its own, and a
kept one is still never reopened (REQ-P4K-088). Letting a kept case reopen once when the object leaves was
the alternative; it would have broken that rule and needed a mark of what the admin had seen.
