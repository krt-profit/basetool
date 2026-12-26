# ADR-0480 — A storage place and its starmap object share one id

- **Status:** Accepted
- **Date:** 2026-12-22
- **Deciders:** Repository owner (@greluc)
- **Related:** supersedes decisions 1, 4 and 5 of
  [ADR-0345](0345-the-p4k-starmap-tree-leads-and-uex-locations-link-to-it.md) · amends
  [ADR-0450](0450-the-p4k-import-proposes-storage-places-and-an-admin-confirms-or-dismisses-them.md) ·
  spec [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (REQ-P4K-034…039, REQ-P4K-086, REQ-P4K-088,
  REQ-P4K-115…117) · #4361 · #4349 · map #4338

## Context

The starmap (#2827) names every place by one id: in its address, in the jumps from stock and in the
stock it shows. Today a place has two. Stock, ships and refinery orders point at `location`; the
position, the kind and the game data sit on `starmap_object`; and the two are joined by a nullable
link, sometimes through a city or a space station. The UEX sync creates the storage places of
cities and stations and renames them on every run, and an import may clear a link it can no longer
match, which would take the stock off the map.

Production on 2026-12-22 held 65 storage places, each with exactly one starmap object. None was
unlinked, none shared its object and none was marked `reference_only`.

## Decision

1. **One id, two tables.** `location.id` becomes a foreign key to `starmap_object.id`, and the
   storage place's id survives. The seven tables that point at `location` and the exchange's stock
   lot keys keep their values; the references to the starmap object's id move instead. `location`
   holds only what an administrator curates: the name, the description, `hidden`, the home-location
   mark and the references to city and space station.
2. **A place needs an imported object and an administrator's confirmation**, UEX cities and stations
   included. UEX creates and renames no storage place any more. An unconfirmed city or station is a
   proposal; one without a starmap object waits for it.
3. **The place follows its station when the game changes the GUID.** When the old object is gone from
   a complete import and the UEX row matches exactly one new object, the import puts the new GUID and
   game data on the place's row and keeps the id. Any other case is a review case. Stock at the wrong
   place is the worst outcome, while a review case costs an administrator one decision, so the match must
   be beyond doubt (the list in REQ-P4K-116): one object only, and the same for the place's city and
   space station. Two applied imports that follow each other directly settle what is new: the first
   lists the old object, the second is the first that lists the new one. The import does not work out
   from older runs whether an object that returns, or one a partial or held-back run added, is the same
   place.
4. **An import neither clears nor moves the link of a place.** An administrator who relinks a station
   moves the place with it, after a confirmation.
5. **`reference_only` is removed**, and with it `location.starmap_object_id`. Both columns go in the
   release that stops using them, an owner-approved exception to the two-phase drop.
6. **The exchange publishes the moved ids as redirects.** The 65 starmap objects whose `bt` changes
   are listed as redirects of the `starmap` domain; names, `uex` and `guid` of the places stay.

## Consequences

- The map, a jump and a stock row name a place by one id, and a place always has an object to show.
- Stock survives a GUID change of its station without an administrator, when the match is beyond
  doubt. A station that returns renamed, or beside an object the catalogue does not fully give, waits
  for an administrator.
- After an import the mass guard held back, an administrator decides about every place whose object got a
  new GUID in it. The box that releases the guard belongs into the first applied import of a patch with
  many changes.
- Nobody can store goods at a station UEX lists before the P4K import knows it. The owner accepted
  this; today it works at once. A warning fires when a live city or station has had no place for more
  than seven days.
- A fresh installation has no storage places before its first P4K import and confirmation.
- Going back to the version before the migration needs the backup taken before the release; the
  alternative is a forward migration.

## Alternatives considered

- **One table.** Stock could then point at any of about 2,100 objects, a planet included, with only
  code to stop it, and the import and an administrator's edit would share one version counter.
- **The starmap object's id survives.** Stock, ships, refinery orders and the lot keys that clients
  hold would all change; only 65 catalogue ids change this way.
- **Keep the nullable link.** The map, the address and every jump would need a rule for a place
  without an object, a case production does not have.
- **UEX keeps creating places.** A place could then exist without an object, which decision 1 rules
  out.

## Amendment 1 (2026-12-23) — relinking a station moves the place or leaves it

Decision 4 let a relinked station take its place along in every case. A station linked to the wrong
object by hand could then not be taken back: the place there takes it over, its link is protected
from then on, and any other link would move the place. So:

- An administrator who links a city or station with a place to another object chooses whether the
  place moves along or stays on its object without that station (REQ-P4K-117).
- A link by which a place would take a city or station needs a confirmation that names the place
  (REQ-P4K-036).

## Amendment 2 (2026-12-26) — an object that is gone leaves a doubt as well

Decision 3 counted only the objects the catalogue lists. When two objects of one name vanished, the only
new one took the place, though it may be the successor of the other. So:

- Every other object of the name, a fitting type and the star system holds the place, whether the game
  still has it, it left in this import or an earlier one, or an administrator hid it. Only the place's
  own object is left out.
- An object that left and has a successor already holds nothing: another object of the same kind was
  first listed when it left or later. Each one that left needs a successor of its own, and the new object
  is none, so two that vanished before one came back still leave the doubt.
- An outpost or a point of interest that may be the new object holds the place too.

The import keeps the objects of earlier GUIDs, so without the second rule a station that got a new GUID
before a storage place was put on it would wait for an administrator at every later change. The rows say
both times: `created_at` when an object was first listed, `p4k_deleted_at` when it left. When an
administrator moves a place to another object, `created_at` therefore follows the object.
