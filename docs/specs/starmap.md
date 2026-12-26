> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** MAP · **Related ADRs:** [ADR-0480](../adr/0480-a-storage-place-and-its-starmap-object-share-one-id.md),
> [ADR-0481](../adr/0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md),
> [ADR-0482](../adr/0482-the-starmap-draws-three-views-from-one-scene.md),
> [ADR-0483](../adr/0483-the-starmap-draws-stock-route-and-measurement-as-layers-that-supply-data-only.md),
> [ADR-0484](../adr/0484-three-js-is-the-frontends-first-third-party-library-minified-by-us-and-loaded-for-3d-only.md)
> **Status:** Implementation in progress; a ticked acceptance item is built. The decisions come from the wayfinder map
> [#4338](https://github.com/krt-profit/basetool/issues/4338); the roadmap item is
> [#2827](https://github.com/krt-profit/basetool/issues/2827).

# Starmap

## Context & goal

The starmap (`/starmap`) shows the game's places where they lie, with what the Basetool knows about
each: equipment, trade, shops and the caller's own and unit stock. Members find a place by name or by
filter, open it from other pages, and measure how far apart two places are and how long the flight
takes.

The map objects come from the P4K import ([`p4k-catalogue.md`](p4k-catalogue.md), REQ-P4K-034…038).
Paths, distances and flight times come from the module `travel`, which the trade routes use as well
([`trade-routes.md`](trade-routes.md), REQ-TRADE-010…013), so one question has one answer. The terms
are in [arc42 §12.11](../arc42/12-glossary.md#1211-starmap).

Configurable values are Spring properties of the module `starmap`, bound and validated at startup; a
value given here is the default.

The map is built in two steps and ships in one version. The **base map** (every section below except
*Measuring*) is finished in all three views first; measuring follows.

## Requirements

### Map objects

#### REQ-MAP-009 — The map shows every visible object and every storage place

- A **map object** is a celestial body (star, planet or moon), a Lagrange point or a place. The map
  shows every object that REQ-P4K-038 makes visible.
- A hidden object with a position and a storage place is drawn too, marked „im Spiel ausgeblendet",
  unless an admin set it to `HIDDEN`.
- **In the place list and the search only**, with a mark that says why, stand: an object without a
  position that has a UEX place or a storage place („Position unbekannt"), a storage place an admin set
  to `HIDDEN`, and a storage place whose object the last import no longer has („nicht mehr im Spiel").
  They are listed for every member, whether anything lies there or not, storage places taken out of
  the pickers (`location.hidden`) included.
- Any other object the import no longer has is gone from map, list and search; a link to it opens its
  details with its name and the mark „nicht mehr im Spiel".
- Object names, descriptions and details are game texts and stay with signed-in members
  (REQ-P4K-033).

**Acceptance**

- [x] A hidden object is drawn once it carries a storage place, and is not drawn when an admin set it
  to `HIDDEN`; the list names it in both cases.
- [x] An object without a position, UEX place or storage place appears nowhere.

#### REQ-MAP-010 — Nine kinds tell the objects apart, and three start switched off

The kind comes from the object's type, its `navIcon` (REQ-P4K-034) and its UEX place: the
planet, moon, city, station, outpost or point of interest of UEX linked to it. A terminal is none:

| Kind | Rule | At first |
| --- | --- | --- |
| Celestial body | type star, planet or moon | on |
| Landing zone | `navIcon` `LandingZone` | on |
| Gateway | linked to a UEX station with `is_jump_point` | on |
| Station | `navIcon` `Station`, or linked to another UEX station | on |
| Outpost | type `Outpost…` | on |
| Lagrange point | type Lagrange point | on |
| Asteroid base | type `Asteroid…` | off |
| Installation | any other `Manmade…` | off |
| Special site | `PointOfInterest`, `NavPoint` | off |

- The first matching rule from the top decides.
- In the **starting state** a single object of a kind that is off still shows when it has a UEX place
  or a storage place. Once a member switches a kind, off means off for all its objects.
  *Zurücksetzen* restores the starting state.

**Acceptance**

- [x] Each rule gives its kind on a fixture object, and a gateway is never a station.
- [x] An asteroid base with a UEX place shows in the starting state and disappears when the member
  switches its kind off.

#### REQ-MAP-011 — Places belong to the nearest body, and the map has four levels

- A place belongs to the nearest planet or moon if that is at most 100,000 km away
  (`starmap.grouping.max-distance`), else it stands free in its system. The game's own parent is not
  used.
- **Overview:** the systems and their jump connections. **System:** the star, planets, gateways, free
  places and Lagrange points; a planet carries the number of its moons and places. **Planet:** the
  planet, its own places and its moons, each with the number of its places. **Moon:** the moon and its
  places.
- The jump connections come from the system graph (REQ-TRADE-028). A gateway without one stands without
  a line.

**Acceptance**

- [x] A place 99,000 km from a moon belongs to it; one 101,000 km from every body stands free.
- [x] The overview draws one line per jump connection of the system graph.

#### REQ-MAP-012 — Crowded places become a group, and important names always show

- Markers that overlap become one group marker with a number, whatever their kinds; it names none.
  Choosing it zooms in until it dissolves, or lists its places when it cannot.
- Celestial bodies, gateways, landing zones, stations and the selected place are never grouped; one
  that would overlap is pushed aside with a thin line to its true spot.
- No name lies on another name, a marker, a body or a button. Only the name of the chosen object always
  shows; where nothing is free, it stands where it covers least, with its line over something else
  only when the letters would cover more. Where no place is clear of the edge and the buttons either, it
  stands where least of it is covered or hidden.
- In the top view and in 3D the name of a celestial body or of the chosen object may stand up to 48 px
  from its outermost ring when nothing beside it is free (owner decision 2026-12-25). A thin line with
  a dot at the object then joins them; a name within 10 px has none.
- That line begins on the map, covers no other name, no body, no button and no symbol of a place and
  crosses no other name's line, and the name stands more than 10 px from every other body. The level's
  own planet is such a body too, except for the line of a place on its surface. Where that cannot be
  kept, the name is left out. Only the name of the chosen object shows even then.
- An object wholly outside the map has no name, except the chosen one.
- The rules above for the place of a name hold while the map rests. While it is dragged, zoomed or
  turned, a name keeps its place beside its object or is left out; none but the chosen object's moves
  elsewhere (owner decision 2026-12-26):
  - The name of a celestial body and its line may pass over markers, signs and other bodies, but not
    over another name, a name's line, a button or the edge of the map. Only in the first 300 ms after
    its return a name may still lie over a line, a button or the edge.
  - A name with a line that stands within 10 px of another body is left out, as at rest.
  - The name of a place is left out as soon as something is in its way, and comes back at rest.
  - The name of a body that was left out comes back at its own place, after 300 ms at the earliest, and
    then stays at least as long, unless it would lie on another name or read as that of another body.
  - The name of the chosen object shows as long as the object is on the map. When it would leave
    the map or come under a button, it moves at once to the free place farthest from both, one beside the
    object first, with the whole name before its short code. Where none is free, it covers least among
    the places at least 28 px from both, and takes the farthest of those that cover the same; only
    where there is no such place does it take the farthest of all, whatever that covers.
- The names look for new places when the map has rested for a fifth of a second, or at once when the
  view jumps in one step, as with reduced motion. A name that still stands well beside its object keeps
  its side then, right beyond the ring or the signs the object has by now.
- Celestial bodies, landing zones, stations and gateways always show their name, shortened or left out
  only where there is no room. Other places show it when chosen or touched, or when there is room.
- The whole level and the names keep out from under the buttons on the map, on a phone too.
- A name beside a mark starts 5 px beyond its outermost ring, so nothing touches its first letter.
- The signs of a layer stand at a corner of their marker, the upper right one first, or beside it,
  where they cover no other marker, sign or button. A name keeps clear of them and starts beyond its
  own; where a moving name passes over them, the name lies on top. In *Schema* they stand between marker
  and name. Only where nothing is free do they take the spot that covers least.

**Acceptance**

- [x] Every place of a crowded planet is reachable at 360 px width, through its marker or its group.
- [x] With the figures of an export, no name of the crowded levels Pyro and Hurston lies on another
  name, a marker or a button, in the top view and in 3D, on a phone, in a low window and on a desktop;
  the chosen object always has its name (`starmap-names.test.mjs`).
- [x] With the same figures, a name that stands apart has a line that leads from its own ring to it and
  covers nothing, no name is farther than 48 px away, a name beside its mark has no line, and nothing
  out of sight has a name. Checked on a phone upright and sideways, in a low window and on a desktop,
  opened, zoomed, moved and turned (`starmap-names.test.mjs`).
- [x] Through a whole turn, a zoom in and out and a drag, no name jumps, no new one appears, and a
  drawing tries at most one place per name (`starmap-names.test.mjs`). Wheel, drag and smooth movement
  wait for the rest, a cut and another view do not (`starmap-steps.test.mjs`).
- [x] In the same movements no name of a body comes back within 300 ms, and one that has come back goes
  sooner only for another name or beside another body; no name of a place comes back; no name lies on
  another, and none with a line stands within 10 px of another body. In a full turn a name comes or goes
  twice at most on average, and on a desktop five of the seven bodies of Pyro have their name on average
  (`starmap-names.test.mjs`).
- [x] Tested with three bodies and two places of Pyro, each chosen and dragged in four directions over
  the top view at zoom 1.5, on five map sizes and without signs of a layer: the name lies on the map
  and clear of the buttons as long as the middle of the object is on the map. It moves only when it
  would come within 20 px of the edge or of a button, and not in two steps running
  (`starmap-names.test.mjs`).
- [x] In the same drags, 320 px each, with every object of Pyro chosen in turn and as long as its middle
  is on the map, its name moves at most three times in a drag. It then covers no more than the place
  where it would stand at rest, up to the 60 px² that a line over something counts, if that place is
  48 px from the edge and the buttons. The name of a Lagrange point, chosen and dragged like that,
  has no line when it would stand free beside the object at rest, and stays whole when the whole name
  would stand there (`starmap-names.test.mjs`).
- [x] On a phone upright, in the top view at zoom 1.5 moved to every side, the name of each object of
  Pyro, once chosen, rests on the map and clear of the buttons as long as the middle of the object is
  on the map (`starmap-names.test.mjs`).
- [x] Once the signs of a layer are switched off or stand elsewhere, no name stays apart from its object
  without a line (`starmap-names.test.mjs`).
- [x] A name starts 5 px beyond the ring of the keyboard cursor, at a celestial body too, in all three
  views (`starmap-names.test.mjs`).
- [x] With both stock layers on, no crate lies on a name or on another marker of a star system, in all
  three views.

### Loading and live update

#### REQ-MAP-013 — The objects load system by system from one cached catalogue

- An **overview** loads first: the systems with their counts, the jump connections and a checksum per
  system. Then the chosen system loads, and the others after it unasked.
- The objects carry what the browser searches and filters: names, codes, nickname, kind, position,
  equipment, terminals and shops. Details, prices, item lists and stock load only when opened.
- While a system is missing, search, list and filters say so („Pyro wird noch geladen"), and „Keine
  Treffer" appears only once all are there. A failed system leaves the rest usable, with „erneut
  versuchen".
- The frontend holds all systems in one catalogue of its own (REQ-DATA-007), hands them out per system
  and answers a request with a known checksum without a body.

**Acceptance**

- [x] A system that fails to load leaves the others usable and can be tried again.
- [x] A second visit without a change transfers no system.

#### REQ-MAP-014 — Changed objects wait behind a hint; stock and prices update in place

| What changed | On an open map | Room |
| --- | --- | --- |
| Map objects: a P4K import, the UEX sync, an admin's change | the hint of REQ-FE-010; a click swaps all changed systems at once and keeps view, selection, tab, filters and measurement | `catalogue`, section `starmap` |
| Prices and items: an open *Handel* or *Läden*, a set commodity filter | in place | `catalogue` |
| Mein Lager, Einheitslager | in place | `inventory` |
| Own ships | in place | `hangar:{own id}` |
| Refinery orders | in place | `refinery` |
| Inventar | read again when the tab opens, when *Mein Bestand* is switched on and when the window returns to the front | none |

- The hint appears only when a checksum differs, so a sync that changes prices alone raises none.
- Map objects that change while a click swaps the systems raise the hint again
  (`starmap-live.test.mjs`).
- A visibility override, a place link, a shop link, a storage place or a surface type an admin
  changes announces the room `catalogue` beside `catalogue-admin` and empties the frontend's
  catalogue.
- Stock is read again only while its tab or the details of a star system or celestial body are open, or
  a stock switch is on.
- Every write that changes a stock the map shows announces the room of its row, whoever makes it: a
  page, the Exchange, an import, the erasure or merge of an account, or a member's first org unit
  joined or last one left, which moves their shared stock (REQ-INV-004).
- A changed value is highlighted briefly in its row. A list is sorted again only when it is opened or
  searched anew, so no row jumps away under the reader.
- An account outside the roles of the room `catalogue` sees a change on its next load.

**Acceptance**

- [x] An admin's visibility change raises the hint on another member's open map, and a price sync does
  not.
- [x] Applying the hint keeps the selected object, its tab and the filters.
- [x] Booking in, a handover, a delivery and the erasure or merge of an account update the stock on an
  open map.
- [x] A member's first org unit joined and last one left announce the stock once when a row moved, and
  not when none did (`InventoryOrgUnitReconcilerTest`).

### Place details

#### REQ-MAP-015 — A place has a fixed head and up to four tabs

- **Head:** name, kind, location (system › planet › moon), armistice, monitoring, faction,
  jurisdiction and the marks of REQ-MAP-009. Name, kind and location show at once; armistice and
  monitoring show only where the source states them.
- **Tabs with a count:** *Überblick · Handel · Läden · Bestand*. An empty tab is left out. The details
  open on *Überblick* unless a link names a tab. Each tab loads on its own, so a failed one leaves
  the others usable and offers to be read again. *Überblick* has no count.
- A button for more rows or for another try stays while it waits, and hands the focus to the first new
  row or the new content.
- **Überblick:** the equipment, the refinery yields with their 7- and 30-day averages
  (REQ-REFINERY-026) and, at the very bottom, the game's description, marked with its language.
- A place with neither a UEX place nor a shown terminal says „Keine Handelsdaten verknüpft". One no
  longer in the game shows head and stock only.

**Acceptance**

- [x] An outpost without trade and stock shows one tab; a landing zone with all of them shows four
  with counts.

#### REQ-MAP-016 — For each fact one source leads

| Fact | Rule |
| --- | --- |
| Equipment | the archive's `amenities` lead; UEX adds what they do not name and never removes one; the origin stands in a tooltip and, for a member without a pointer, in the list *Herkunft der Angaben* below the equipment. An amenity the map does not know shows under its English name |
| Loading dock | an admin's override beats both |
| Refinery | REQ-REFINERY-020 only, so the map names the refineries a refinery order offers |
| Jurisdiction | the archive's name leads (REQ-P4K-034), in the page's game-text language (REQ-P4K-023) and in English where it has no German one; UEX names it only where the archive gives no name |
| Faction | the name UEX gives; the archive states only the key of the record (REQ-P4K-034), which is not shown |
| Armistice, monitoring | UEX only |

An out-of-service station shows the equipment the archive lists, also in filters and counts; the owner
accepted this.

**Acceptance**

- [x] A clinic only UEX names and a freight elevator only the archive names both show, each with its
  origin.
- [x] A place shows the archive's name of its jurisdiction although UEX gives another, and the name
  UEX gives where the archive has none.
- [x] A station the archive calls a refinery without a live UEX refinery terminal is not shown as one.

#### REQ-MAP-017 — *Handel* lists the commodity terminals with prices and ages

- Per commodity terminal: its loading modes and largest box, and per commodity the buy price, the sell
  price, the reported stock or demand, and the age. A commodity links to its material page. A stock or
  demand of zero shows as „0 SCU", a missing one as unknown.
- Ages follow REQ-TRADE-004. An expired price still shows, muted, and never counts as a best price.
- A terminal an admin hid does not appear. One without any reported price stays and says so.
- The tab's count is the number of commodity terminals.

**Acceptance**

- [x] An expired price is shown muted at the place and is not named as the best price of its area.

#### REQ-MAP-018 — *Läden* lists the shops and searches their items

- One row per shop with name, kind and number of items, by name. Shops with the same name keep a
  fixed order.
- A shop linked to a UEX terminal has the terminal's name. Any other shows its registry name, or that
  of its entity, tidied: a technical prefix (`SCShop_`, `RS_`, `XS_`, `S_`, `M_`, `L_`, `XL_`, `XT_`)
  and the name of its place go, underscores become spaces, and words written together stay
  („TammanyAndSons_Lorville" → „TammanyAndSons"). Where nothing would be left, the name stays as it
  is. Every page names a shop this way (REQ-P4K-044).
- Shops without items to open that share name and kind fold into one row with their number
  („CryAstro Resupply All · Laden · 7×"), which opens nothing. A shop with items always has its own
  row. The tab counts shops, not rows.
- A shop opens its item list with price and age, loaded page by page and searchable. A price older
  than 30 days (`starmap.shops.old-after-days`) is marked „alt" and stays.
- Items only the linked P4K shop's list names stand below as „Preis unbekannt". A P4K shop without a
  UEX terminal appears without prices.
- Vehicle dealers, rentals and fuel stations show by name only, since their prices are not synced.
- Shops of the game that are linked to a UEX terminal share its row and stand at the terminal's
  place, wherever the game puts them. One linked to a commodity terminal belongs to *Handel* instead,
  and one at a terminal an admin hid stands at its own place and shows without prices.
- Priced items come first, then by name. The search covers the English and the German name. A screen
  reader hears the number of items found. Escape empties the search first and closes the details then.

**Acceptance**

- [x] A shop with about 1,000 items opens page by page, and its search reaches all of them.
- [x] An unlinked shop shows its tidied name, on the map and on an item's page.
- [x] Shops of one name and kind without items are one row with their number; one with items or of
  another kind has its own row, and the tab still counts every shop.
- [x] A shop is found by its shown name and by its name in the game.

#### REQ-MAP-019 — A celestial body and a system count what lies on them

- The first row of a level („Über Hurston") opens them, and so does choosing the level on screen again.
- Counts per kind and per equipment („Raffinerie 3"), and per stock source the entries and places
  („Mein Lager: 14 Einträge an 3 Orten"). The counts ignore the filters. Amounts are never summed.
- Choosing a count sets the map's filter (REQ-MAP-022); the filter's chip flashes, and a message
  offers *Rückgängig*, which hands the keyboard focus to the filter button. Choosing a stock source
  switches on its block and *Nur Orte mit Bestand* and narrows both to that source.
- A search for one commodity sets the commodity filter and names the area's best buy and sell price
  with place and age. An expired or unknown price is never the best, and neither price nor name of the
  commodity before stands there while the next one loads or fails.
- The details read both stock blocks while they are open, whatever stock layers are on.

**Acceptance**

- [x] Choosing „Raffinerie 3" on a planet filters the map, and *Rückgängig* restores the filters.

### Stock

#### REQ-MAP-020 — *Bestand* shows six sources in two blocks, under the rights of their pages

| Block | Sources | Scope |
| --- | --- | --- |
| *Meins* | Mein Lager, Inventar, own ships, own refinery orders | everything of the caller, whatever unit is active |
| *Einheit* | Einheitslager, refinery orders of the unit | the active unit; without one the caller's whole reach (REQ-ORG-032), headed „Alle meine Org-Einheiten", each row with its unit's shorthand |

- One read-only section per source with its count: Lager one row per material or item with its sum,
  ships by type and manufacturer, refinery orders by their output materials, status and time left. In
  *Einheit* a material or item has one row per org unit. Each section's title links to its page
  filtered to the place, and a long section loads more on demand.
- Refinery orders are the open, running and ready ones. A hidden loaner counts nowhere
  (REQ-HANGAR-044).
- *Einheit* names no owners. An own shared entry stands in both blocks („Gold 150, davon 100 von
  dir"). A section's count is the number of entries its rows stand for; the tab's count adds them up,
  an entry that stands in both blocks counted once.
- The tab is read again each time it opens and when the window returns to the front, and keeps the
  pages of a section that were loaded, one asked for meanwhile included.
- A tab of the details that never loaded says so and offers to be read again. Once it has loaded, a
  failed read keeps its content with an open shop, its page and the typed text, and a note above it
  („Nicht aktualisiert. Du siehst den letzten Stand.") offers *Erneut versuchen*.

**Nothing leaks.** These rules bind every read of stock on the map:

1. Every row, count, sign and filter result comes from the backend, from the same scoped query as the
   source's page (ADR-0481). The browser never receives data in order to hide it.
2. What is missing for lack of rights is not hinted at.
3. A place is listed because it is a storage place, never because something lies there.
4. Ships of other members never appear, not even as a number, for officers and admins as well.
5. An admin sees *Meins* only for themselves.
6. A caller without a unit in reach has no block *Einheit*.

**Acceptance**

- [x] For each source, the map shows a caller exactly the entries its page shows them at the place,
  for a member, a Logistician, an officer and an admin.
- [x] Another member's ship at a place changes no row, count, sign or filter result for an officer.
- [x] A place where only entries outside the caller's reach lie looks the same as an empty one.
- [x] A failed read of an open tab leaves what it shows and adds the note.

#### REQ-MAP-021 — Two layers mark the places with stock

- The layers *Mein Bestand* and *Bestand der Einheit* start off and are remembered per browser. Their
  data loads only once one is on.
- A place with stock carries a small crate, filled for own stock, outlined for the unit's, side by
  side when both apply. A group marker and a celestial body carry it when something below them has it.
  The crate has no number. The rows of the list show the same crates with their names.
- The places are read again when a layer is switched on and when the window returns to the front. A
  read that failed keeps the crates and offers to be repeated.

**Acceptance**

- [x] With both layers off the map requests no stock.
- [x] A planet carries the filled crate when own stock lies on one of its moons.

### Search and filters

#### REQ-MAP-022 — A search finds places by name and never changes the map while typing

- It matches the English and German game name, the UEX name, code and nickname, the curated name of a
  storage place, and the names of terminals and shops; such a hit is the row of its place with
  „Terminal: …". Text is folded as in the quick access (REQ-UI-026).
- It covers all systems, places without a marker and kinds that are off. Hits in the area on screen
  come first, then a hit on the place's own name before one on another name, a terminal or a shop. The
  order stays while the member goes from hit to hit. Choosing a hit moves there and opens its details;
  the chosen place shows on the map even while its kind is off.
- With a filter set, it covers the matches of the equipment, commodity and stock filters and announces
  the rest: „1 weitere Fundstelle außerhalb des Filters: Filter aufheben".
- A commodity is a filter, not a search term. The search text stays in the browser; it is neither sent
  nor put into the address.

**Acceptance**

- [x] „Lorville" and a part of its UEX code find the same place; a terminal's name finds its place.
- [x] No request and no address contains the search text.

#### REQ-MAP-023 — Four filters combine with AND

| Filter | Choice | Several values |
| --- | --- | --- |
| Kind | the nine kinds as switches | any of them |
| Equipment | refinery, clinic, refuel, repair, freight elevator, loading dock and the other `amenities`, by REQ-MAP-016 | the place has all of them |
| Commodity or item | one; a commodity with *kaufen* or *verkaufen* | one only |
| *Nur Orte mit Bestand* | an addition below the two stock switches, inactive while both are off | either of the blocks that are on |

- Filters apply to all systems; the overview shows the matches per system. A place that does not match
  leaves the map. Celestial bodies and gateways stay, and their numbers count matches only. The chosen
  object stays whatever would hide it.
- The list leaves out a gateway that does not match, and with a filter besides the kinds a star, planet
  or moon that holds no match, unless the chosen object lies on it. With the celestial bodies switched off, a planet
  or moon that still holds a shown place stays, because the way to that place leads through it.
- *Nur Orte mit Bestand* is not remembered and switches off with the last stock layer. It reads the same
  places as the layers, so a place it leaves out lies outside the caller's stock or outside their
  rights, and the page does not tell which.
- Switching a stock block off takes the filter by one of its sources (REQ-MAP-019) with it.
- Emptying the field for the commodity or choosing „Keine Ware" ends its filter; typing alone changes
  nothing. A search that failed says so in the list. Escape closes the open list first and the panel
  then.
- The filter panel offers the equipment that at least one loaded place has. Its numbers are those of
  the star system on screen, in the overview those of all systems, whatever the filters are. A tile
  holds its longest name and a number of three digits, on two lines where it is narrow.
- A match whose kind is off stays off, and the list says „5 weitere Treffer in ausgeschalteten Arten:
  einblenden".
- Active filters show as removable chips and are counted on the filter button. *Zurücksetzen* restores
  the kinds' starting state and clears the rest.
- Commodity, item and stock are asked from the backend, which returns the matching places only. A
  failed request is shown as one, never as „Keine Treffer".

**Acceptance**

- [x] Two equipment values leave only places that have both; two kinds leave places of either.
- [x] With a stock filter the list names no moon without a match.
- [x] Every tile of the panel holds its name and a three-digit number, on a phone and a desktop.
- [x] A failed stock filter shows the failure and keeps the last state.
- [x] An emptied commodity field and „Keine Ware" after typing end the filter.

#### REQ-MAP-024 — A commodity filter lists its places by price

- The matches are all places that trade the commodity in the chosen direction, best price first, with
  the price's age. Expired prices and „Preis unbekannt" follow at the end, muted. An item filter lists
  the places whose shops sell it the same way.
- A place stands in the list once, with its best terminal. An item's price counts as expired after the
  days of REQ-MAP-018 (`starmap.shops.old-after-days`). The list covers all systems, whatever level is
  on screen, and names the systems that are not loaded.
- The filter starts empty on every visit and is not remembered.

**Acceptance**

- [x] A better but expired price stands below every price that is not expired.

#### REQ-MAP-025 — One place list is the result list and the text alternative

- Without a search it lists the area on screen, grouped by celestial body; with a filter the matches;
  with a search the hits of all systems.
- A body stands first in its own group, followed by its places, ordered by kind and then by name. A
  moon is a group of its own after its planet. The star and the places without a body stand first,
  under „Frei im System", the star in the lead.
- A system, planet or moon states how many places it holds; the number of a planet includes the places
  of its moons.
- Everything the map offers for a place works from the list by keyboard and screen reader. Places
  without a marker stand in it. In 3D it names a place on the far side „auf der Rückseite".

**Acceptance**

- [ ] A member selects a place, opens a tab, filters and measures without the drawing, by keyboard
  alone.

### Views and drawing

#### REQ-MAP-026 — The member chooses between *Aufsicht*, *Schema* and *3D*

- All three draw one scene (ADR-0482) and can do the same: selection, filters, stock and measuring. The
  map opens in *Aufsicht*; the browser remembers the last choice.
- A view keeps the direction and compresses the distance from the centre as `(d / dmax)^0.6`. *Schema*
  shows the tree of bodies and places without position or distance. Numbers are always real.
- Switching the view keeps level, selection, filters, layers and measurement. All views stand on the
  canvas colour.

**Acceptance**

- [ ] Each acceptance scenario of selection, filter, stock and measuring passes in all three views.

#### REQ-MAP-027 — A member moves through the levels by tap, zoom, breadcrumb and keyboard

- Tapping a body or zooming into it enters it; the breadcrumb leads back. Zooming out leaves exactly
  one level per movement, followed by a pause of 0.6 s. *Aufsicht* zooms 1 to 24 times within a level.
- A screen reader hears the level entered, the object the keyboard stands on, a selection, a group
  zoomed into or opened in the list, and a cleared selection.
- An object stays in view from its choice until the member moves the map, also when its details take
  room from the map. The list shows its row, wherever the choice came from, and the page never scrolls.
- Arrow keys go to the next object in that direction, Enter selects or enters, Escape clears the
  selection and then goes one level up, plus and minus zoom. Buttons for one level up, zoom and reset
  stand on the map. In the overview the button for one level up stays in place and has no effect, which
  a screen reader hears.
- The drawing shows its focus frame to the keyboard only; a tap or a drag does not bring it up.
- `prefers-reduced-motion` replaces movements by a cut.

**Acceptance**

- [x] The way from the overview to a moon's outpost and back works by keyboard alone.
- [x] Dragging the map with the mouse shows no focus frame; reaching it by keyboard shows the one of
  the design system (`StarmapFocusFrameE2eTest`).

#### REQ-MAP-028 — The 3D view loads on demand and is optional

- three.js loads only when the member chooses 3D (ADR-0484). A browser without WebGL 2 is not offered
  the view; a remembered 3D choice then opens *Aufsicht*.
- The globe hides its far side. Choosing a place there, in the list too, turns the globe to it.
- While it loads, the view on screen stays and a note says so. When loading fails, the note offers to
  try again.
- Dragging turns the globe about its pole and tilts it up to 85° either way; the star field turns with
  it. Zoom works as in *Aufsicht*. In the overview dragging moves the map.
- The view draws only when something changes, and restores itself after a lost WebGL context.

**Acceptance**

- [x] The page in *Aufsicht* requests no file of three.js.
- [x] The view runs under the enforced Trusted Types policy without a violation.
- [x] A place on the far side has no marker, is named so in the list and comes to the front when it is
  chosen.

#### REQ-MAP-029 — The map is drawn with own graphics only

- One symbol per kind of place, all in one light gray; the shape alone tells the kind. Orange marks
  the selection only. Status and department colours are not used for kinds.
- A planet is a disc in its `--krt-planet-*` tone, or its hash tone without one; a moon takes its
  planet's tone, muted; stars share one warm white. A body shown large becomes a surface of its type
  (REQ-P4K-118), rock without a type, with a ring in the tone, generated in the browser and seeded by
  its id. Every body has a light edge that reaches 3 : 1 against the canvas.
- No image file, no Fan Kit asset and nothing traced from the game is used, so the page carries no
  Fan Kit band (REQ-UI-018).
- Symbols, tones, surfaces and controls come from the design system.

**Acceptance**

- [x] The kinds are told apart by shape under a grayscale filter and with forced colours.
- [x] A body shown large carries the surface of its type, which looks the same on every visit.

#### REQ-MAP-030 — A star field lies behind the map

- It covers the map area only, is generated and does not move by itself; in 3D it turns with the view.
  Its dots are smaller and darker than any marker (one per about 5,200 px², 18 to 48 % opacity).
- It is hidden from screen readers and off under forced colours. A switch turns it off; it starts on
  and is remembered per browser.

**Acceptance**

- [x] The star field is absent under forced colours and from the accessibility tree.

#### REQ-MAP-031 — Layers supply data, and the views draw them

- A layer registers, has a place in the order and can be switched on and off (ADR-0483). It supplies
  paths over map objects, badges and signs, a list, the objects that must stay single and what steps
  back. It draws nothing itself.
- A point of a layer sits at a map object or on a path. Free coordinates are not supported.
- The first layers are the two of REQ-MAP-021; the measurement and the trade route follow.
- View, layers and star field share one menu on the map, whose button names the current view.

**Acceptance**

- [x] A test layer with a path, a badge and a sign appears in all three views without a change in
  them.

#### REQ-MAP-032 — The page has three arrangements

- **From 1200 px:** the place list on the left (300 px), the map, the details on the right (380 px).
- **768 to 1199 px:** one column on the right; the details replace the list, and closing brings it
  back.
- **Below 768 px:** the details are a sheet from below with three heights (head only, half, 82 %). The
  place list uses the same sheet.
- The head and the tabs stay in place while three rows of 44 px fit under them; on a lower page the
  whole panel scrolls. It starts at its top when another place opens and at the least height.
- These widths are those of the page itself, not of the window, so a pinned navigation rail counts. The
  page is a size container and arranges itself by container queries (REQ-UI-009).
- The map fills the window between the header and the pinned footer, on a phone the tab bar, and the
  page does not scroll. In a low window, where the footer follows the content (REQ-UI-009), the map
  reaches the lower edge and the page scrolls only to the footer. In a window too low for its least
  height the end of the map comes to lie above the footer or the tab bar.

**Acceptance**

- [x] The page works on the six device classes of REQ-UI-009 without sideways scrolling.
- [x] On a phone held sideways and in a low desktop window the map with its buttons and the list show
  in full on the first screen (`PageFooterE2eTest`, `StarmapE2eTest`).
- [x] The page scrolls only in a low window, and there the map can be scrolled out from under the
  footer or the tab bar, its buttons included.

### Address, jumps and access

#### REQ-MAP-033 — The address names the object, the tab and the filters

- `/starmap` takes the chosen object by its id (a system, body or place), the open tab, kinds,
  equipment, and one commodity or item with its direction. The object also sets level and position.
- An open route or flight stands in the address by kind and id (REQ-TRADE-193).
- **Never in the address:** zoom and centre, the search text, the stock switches, *Nur Orte mit
  Bestand*, a stock source and a measurement.
- Filters in a link replace the remembered ones (REQ-UI-017); a commodity is applied but not
  remembered. A link without filters leaves the remembered ones alone.
- An unknown id opens the map with „Ort nicht gefunden". An unknown commodity or item is dropped
  with „Ware oder Gegenstand nicht gefunden", without an offer to try again. The id of an object
  that was merged or moved opens the object it redirects to (REQ-P4K-115, REQ-P4K-116).
- Choosing an object adds a step to the browser history, a filter change does not. A link opens in the
  same tab.

**Acceptance**

- [x] A copied address opens the same object, tab and filters for another member.
- [x] A link to a moved id opens the place it redirects to.
- [x] A link with an unknown commodity opens the map without a filter and says so.

#### REQ-MAP-034 — A map symbol leads from a place name to the map, and the map leads back

- Read views show one shared map symbol behind the name of a linked place, labelled „<Ort> auf der
  Sternenkarte zeigen", with a touch area of 44 px on a phone. The name itself is no link.
- **From:** Mein Lager, Einheitslager, Hangar, Inventar, the refinery list and detail, stock and
  refinery orders on job orders and missions, purchasing deliveries, the terminals of the material
  page, the dashboard cards, and the admin pages *Lagerorte* and *Sternenkarte verwalten*. Not from selection
  fields, a mission's meeting point and other admin pages.
- A jump from stock opens *Bestand*, one from a terminal *Handel*, any other *Überblick*. A name
  without a map object has no symbol. After a redraw no symbol leads to the place that stood there
  before; while the map does not answer, a name a script renders stands without one.
- The material page links „Verkaufsorte auf der Karte" and „Kauforte auf der Karte", each only when
  such places exist.
- **Back:** each section of *Bestand* opens its page filtered to the place by id: the two Lager pages,
  the Hangar (REQ-HANGAR-045), the Inventar (REQ-INV-076) and the refinery list (REQ-REFINERY-031). A
  commodity opens its material page.

**Acceptance**

- [x] Each listed page shows the symbol at a linked place and none at an unlinked one.
- [x] The stock a job order unfolds below a material shows it at each entry and opens *Bestand*
  (`orders-detail-inventory.test.mjs`).
- [x] A redrawn list and a late answer leave no symbol of another place, and a list of more than 100
  places gets its symbols (`krt-map-symbols.test.mjs`).
- [x] A link from *Bestand* opens a page that lists exactly the section's entries.

#### REQ-MAP-035 — Every signed-in member may open the map

- The page and its reads are gated `isAuthenticated()`. There is no role of its own. Stock follows
  REQ-MAP-020.
- „Sternenkarte" stands in the group *Einsatz & Flotte*, and the admin page is „Sternenkarte
  verwalten" (REQ-UI-026). The quick access finds places (REQ-UI-033).
- Reads of commodity and stock filters share a budget of 120 per minute and member
  (`starmap.filter.budget`, REQ-SEC-033). Beyond it the last state stays with a note, and the page
  tries again after `Retry-After`, never before, whatever the member switches meanwhile.
- Stock is cached nowhere (`no-store`, REQ-SEC-031). Every read that names a place, a shop, a commodity
  or an item carries its id in the query string, on the page's addresses and on the backend's; a star
  system stands in the path, because the page reads every system anyway. No log line and no metric
  label names a member, place, search text, commodity, ship or stock.
- Reading the map changes nothing and records no audit event (REQ-AUDIT-001). Its one writing place,
  the step buttons of a running flight, follows the flight's rules (REQ-TRADE-194).

**Acceptance**

- [x] A signed-out request is sent to the login; an account without a unit opens the map without the
  block *Einheit*.
- [x] A member who has used up the 120 filter requests gets `429` with `Retry-After`.
- [x] The log of a read of a place, a shop, a commodity or an item holds none of their ids
  (`StarmapControllerTest`, `StarmapControllersMvcTest`).

#### REQ-MAP-036 — The map is measured and watched

- `basetool_starmap_objects{kind}` counts the map objects by kind. The measuring metrics are
  REQ-MAP-007. Request times, caches, refused requests and the quick access use the existing metrics.
- Alerts, all `warning`, each with a promtool rule test that fires and stays silent:
  - `StarmapObjectsMissing`: no map objects, or over 20 % fewer than the day before, for 15 minutes.
  - `StarmapErrors`: over 5 % server errors on the map's addresses for 10 minutes.
  - `StarmapSlow`: the p95 of the map's addresses above 1 s for 10 minutes.
- The dashboard `17-starmap` shows objects by kind, requests, errors and times of the map's addresses,
  the catalogue cache, refused requests and measurements.

**Acceptance**

- [x] Every alert has a rule test; every panel queries an existing metric.

### Measuring

#### REQ-MAP-001 — A measurement is a chain of up to ten measuring points

- A **measuring point** is a place, a Lagrange point or a celestial body. A star system is none.
- A measurement holds 2 to 10 points (`starmap.measure.max-points`). The way between two consecutive
  points is a **section**. Each section and the total show.
- A measurement lives in the browser tab. It survives a reload and a change of page and ends with
  *Beenden* or with the tab. It is not in the address of the map and is stored nowhere else.

**Acceptance**

- [ ] An eleventh point is refused by the page and by the backend.
- [ ] A reload keeps the chain; a new tab starts without one.

#### REQ-MAP-002 — The distance of a section is the flown path

- The main value is the flown path of REQ-TRADE-010…012 and REQ-TRADE-029: around bodies over
  quantum-travel waypoints, through gateways between systems, and as an arc between two surface
  places of one body. The map draws the same path.
- The straight line shows beside it only where it differs within one system. Between systems there is
  none, since each system has a frame of its own.
- A section across systems names its gateways.
- Every distance carries "≈". Bodies turn in the game while the stored positions are fixed; the help
  says so, and a single section carries no note of its own.

**Acceptance**

- [ ] A section past an obstructing planet shows the path over its waypoint and the straight line.
- [ ] A section between two systems shows no straight line and names its gateways in order.

#### REQ-MAP-003 — A celestial body is measured to its surface

- A section to a planet or moon ends at its surface, by the body radius of the P4K catalogue. From a
  place in its orbit this is the height, without a time.
- A body without a known radius is measured to its centre, marked estimated. The obstruction radius
  is never used as the body radius.
- A star gives a distance only.
- A place on a body's surface cannot be measured to that body.

**Acceptance**

- [ ] A station in orbit measured to its planet shows the height and no time.
- [ ] An outpost measured to its own moon is refused with the reason.

#### REQ-MAP-004 — The flight time needs a ship and leaves out start and landing

- The member picks one ship: from their own hangar, or from all ship types with a quantum drive,
  also those without cargo space. The effective drive follows REQ-TRADE-019 and can be changed.
- Until then only the distance shows, with "Schiff wählen", and the path has the fewest crossings,
  then the shortest distance (REQ-TRADE-029).
- With a ship the path is the fastest for its drive. The time is the quantum jumps with their
  overheads (REQ-TRADE-011) plus the constant per jump tunnel (REQ-TRADE-013), labelled "ohne Start
  und Landung". A tunnel too small for the ship is closed (REQ-TRADE-031).
- The ship and its drive are remembered per browser (REQ-UI-017).

**Acceptance**

- [ ] A ship without cargo space can be chosen and gives a time.
- [ ] The time of a section equals the travel part of a trade-route leg between the same places with
  the same drive.

#### REQ-MAP-005 — "Gemiedenes beachten" applies the avoided connections and systems

- The switch applies the two lists of the trade-route form (REQ-TRADE-029). It is always visible,
  starts off and is remembered per browser; while on it has a yellow frame and a hint.
- On, a detoured section names the detour and its extra time, and the map shows a warning at it. A
  point the lists make unreachable reads "nicht erreichbar", never "unbekannt".
- Off, the fastest path the ship can fly counts.

**Acceptance**

- [ ] With an avoided connection a section shows its detour and extra time only while the switch is
  on.

#### REQ-MAP-006 — A gap reads "unbekannt", a failure reads as a failure

- Without a position the UEX orbit distance steps in, marked estimated (REQ-TRADE-010). Without that
  the section is "unbekannt" with its reason, and so is the total; the known sections keep their
  values. Distance and time are judged separately.
- A failed calculation is shown as a failure with a retry, never as "unbekannt".

**Acceptance**

- [ ] One unknown section leaves the others' values and makes the total unknown.
- [ ] A backend error shows the failure state and keeps the chain.

#### REQ-MAP-007 — Measuring is a direct request that works whatever the trade-route switch says

- The backend computes a measurement in the request, without a route job, on the geometry `travel`
  keeps ready (REQ-TRADE-043), also while `traderoutes.enabled` is off.
- Every signed-in member may measure. A member has a budget of 60 measurements per minute
  (`starmap.measure.budget`, REQ-SEC-033), beyond it `429` with `Retry-After`; the last result stays
  visible with a note, and the page tries again after that time.
- Measuring changes no data and records no audit event (REQ-AUDIT-001).
- `basetool_starmap_measurements_total{outcome}` counts measurements by `complete`, `estimated`,
  `unknown`, `unreachable` and `failed`; `basetool_starmap_measurement_duration_seconds` times them.
  Neither carries a member, place or ship (REQ-OBS-006).

**Acceptance**

- [ ] With the trade-route switch off a measurement answers.
- [ ] The 61st measurement of a member within a minute answers `429` with `Retry-After`.
- [ ] A benchmark of ten points across systems is recorded before the budget is final.

#### REQ-MAP-008 — A measurement is started, extended and ended on the map or from the list

- **Start:** *Messen* on the map, or *Von hier messen* in the details of an object.
- **Extend:** while measuring, choosing a marker, a row of the place list or a search hit appends it;
  the last point can be taken back. Tapping a celestial body enters it; "… selbst messen" appends the
  body itself.
- **End:** *Beenden* or Esc.
- All of it works from the place list by keyboard and screen reader.
- The path is a white dashed line with lettered points, in all three views, its numbers real while
  the drawing is compressed. In the Schema a section is one line with its distance and time.
- A measuring point stays visible whatever filter or kind switch would hide it, and is never grouped.
  Up to 768 px, from two points on, only measuring points and celestial bodies keep their names.

**Acceptance**

- [ ] A chain of three points is built, shortened and ended by keyboard alone.
- [ ] A measuring point stays drawn when a filter is set that does not match it.

## Out of scope

- Notes at places ([#4346](https://github.com/krt-profit/basetool/issues/4346)).
- The live positions of units ([#2828](https://github.com/krt-profit/basetool/issues/2828)).
