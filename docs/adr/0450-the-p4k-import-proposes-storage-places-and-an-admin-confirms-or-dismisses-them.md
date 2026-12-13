# ADR-0450 — The P4K import proposes storage places, and an admin confirms or dismisses them

- **Status:** Accepted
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
