> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-22.
> **Owner area:** MAP · **Related ADRs:** [ADR-0480](../adr/0480-a-storage-place-and-its-starmap-object-share-one-id.md),
> [ADR-0481](../adr/0481-travel-geometry-and-the-starmap-are-two-modules-and-stock-reaches-the-map-through-an-spi.md),
> [ADR-0482](../adr/0482-the-starmap-draws-three-views-from-one-scene.md),
> [ADR-0483](../adr/0483-the-starmap-draws-stock-route-and-measurement-as-layers-that-supply-data-only.md),
> [ADR-0484](../adr/0484-three-js-is-the-frontends-first-third-party-library-minified-by-us-and-loaded-for-3d-only.md)
> **Status:** Base map implemented. Private 3D surfaces are approved for development under
> [ADR-0531](../adr/0531-private-starmap-media.md) and disabled pending acceptance.
> [#4338](https://github.com/krt-profit/basetool/issues/4338) records the
> decisions for [#2827](https://github.com/krt-profit/basetool/issues/2827).
> [#4385](https://github.com/krt-profit/basetool/issues/4385) tracks the shared storage-place id rollout.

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

The base map and measuring work in all three views. Private 3D surfaces are a separate deliverable
under [#4681](https://github.com/krt-profit/basetool/issues/4681).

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
  *Alle zurücksetzen* restores the starting state.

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
  only when the letters would cover more. Where no place is clear of the edge, the buttons and the filter
  chips either, it stands where least of it is covered or hidden.
- In the top view and in 3D the name of a celestial body or of the chosen object may stand up to 48 px
  from its outermost ring when nothing beside it is free (owner decision 2026-12-25). A thin line with
  a dot at the object then joins them; a name within 10 px has none.
- That line begins on the map, covers no other name, no body, no button, no filter chip, no badge or
  sign and no symbol of a place and crosses no other name's line, and the name stands more than 10 px
  from every other body. The level's own planet is such a body too, except for the line of a place on
  its surface. Where that cannot be kept, the name is left out. Only the name of the chosen object
  shows even then.
- An object wholly outside the map has no name, except the chosen one.
- The rules above for the place of a name hold while the map rests. While it is dragged, zoomed or
  turned, a name keeps its place beside its object or is left out; none but the chosen object's moves
  elsewhere (owner decision 2026-12-26):
  - The name of a celestial body and its line may pass over markers, signs and other bodies, but not
    over another name, a name's line, a button, a filter chip or the edge of the map. Only in the
    first 300 ms after its return a name may still lie over a line, a button, a chip or the edge.
  - A name with a line that stands within 10 px of another body is left out, as at rest.
  - The name of a place is left out as soon as something is in its way, and comes back at rest.
  - The name of a body that was left out comes back at its own place, after 300 ms at the earliest, and
    then stays at least as long, unless it would lie on another name or read as that of another body.
  - The name of the chosen object shows as long as the object is on the map. When it would leave
    the map or come under a button or chip, it moves at once to the free place farthest from the edge,
    the buttons and the chips, one beside the object first, with the whole name before its short code.
    Where none is free, it covers least among the places at least 28 px from all of them, and takes
    the farthest of those that cover the same; only where there is no such place does it take the
    farthest of all, whatever that covers.
- Badges lie over the names. While the map moves, the name of a celestial body or of the chosen object
  and its line pass under a badge, so that the badge stays readable and the name does not vanish. At
  rest every name but the chosen one keeps clear of the badges.
- The names look for new places when the map has rested for a fifth of a second, or at once when the
  view jumps in one step, as with reduced motion. A name that still stands well beside its object keeps
  its side then, right beyond the ring or the signs the object has by now.
- Celestial bodies, landing zones, stations and gateways always show their name, shortened or left out
  only where there is no room. Other places show it when chosen or touched, or when there is room.
- The whole level and the names keep out from under the buttons and the filter chips on the map, on a
  phone too. What lies over the map is cut off at the side where that costs the least room. Where the
  chips would leave less than 200 × 120 px, the level takes the room beside the buttons alone, and the
  chips may lie over it.
- Below 768 px of the page's width or 520 px of its height the filter chips are one row that scrolls
  sideways beside the buttons and fades at a cut edge; on a larger page they wrap. A chip wider than the
  row ends in an ellipsis and has its full text in `title`. An added chip comes into view, one added
  under a full sheet once the sheet is lower, and so does one with the keyboard focus. When a chip is
  taken away, the focus goes to the button of the next one, else of the one before it, else to the
  filter button.
- A name beside a mark starts 5 px beyond its outermost ring, so nothing touches its first letter.
- Names lie over the ways of the layers and carry the canvas-coloured outline of the design system. Among
  the free spots of its text beside the object a name takes one that no way runs through, if there is
  one. A way alone never shortens a name. Only when the map rests does a name leave its place beside
  the object for such a spot; a name that stands apart keeps its place. In *Schema* the ways run
  beside the names.
- The badges and signs of a layer stand at a corner of their marker, the upper right one first, or
  beside it, where they cover no other marker, badge, sign or button, and in the overview no name of a
  system and no number of places under it. Badges take their spot first. A
  second badge of one place may stand beyond the first. A name keeps clear of them and starts beyond
  its own; the moving name of a celestial body or of the chosen object that meets them lies over the
  signs and under the badges. In *Schema* the badges stand left of the marker, or right of it where
  the left is cut, and the signs between marker and name. Only where nothing is free do they take the
  spot that covers least. The celestial body a level belongs to fills the map; its badge stands at the
  end of the way, in a free spot near the middle of the body, and on no way if it can. It takes its
  spot after the badges of the places. While the middle of the body is off the map, the badge is left
  out.
- The text of a way stands beside its line and on no name, line of a name, marker or its ring, badge,
  sign, button or other text, the number of places under a system included: above or below a point of
  the line, or left or right of it, at most 30 px away, in all three views. On a steep line a text
  above or below a point may lie across the line. No other way may lie nearer to a text than its own,
  so a number never seems to belong to the wrong way. Without such a spot it is left out; the panel has
  the number. The mark where a way leaves the level stands whole on the map, at the nearest free spot
  around its place, on no line of a name either.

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
- [x] At rest a name gives way to a new way where a spot beside it is open, in a movement it stays, and
  the mark where a way leaves the level lies on no line of a name (`starmap-ways.test.mjs`).
- [x] The moving name of a celestial body and its line pass over a sign and under a badge, that of a
  place gives way to both (`starmap-ways.test.mjs`, `starmap-names.test.mjs`).
- [x] When a filter chip comes over a name while the map moves, that of a place and one whose line it
  covers are left out, and the chosen name moves clear of it (`starmap-ways.test.mjs`).
- [x] With long names of the Lagrange points of Pyro, no new way shortens a name whose place is free.
  The text of a way lies on no line of a name, no such line runs over a badge or under a filter
  chip, and no name stands under a chip, one that comes under it included (`starmap-names.test.mjs`).
- [x] A name starts 5 px beyond the ring of the keyboard cursor, at a celestial body too, in all three
  views (`starmap-names.test.mjs`).
- [x] With both stock layers on, no crate lies on a name or on another marker of a star system, in all
  three views.
- [x] In all three views, a badge beside signs, beside another badge or near a neighbour lies on no
  name, sign, badge or foreign marker (`starmap-ways.test.mjs`).
- [x] In the overview, badges and signs lie on no name and no number under a system, also with a long name
  (`starmap-ways.test.mjs`).
- [x] In *Aufsicht* and *3D*, on a phone and a desktop, the badge of the level's own body stands beside
  the end of the way, also with places around it, and on no way (`starmap-ways.test.mjs`).
- [x] While the level is dragged, that badge moves with the body without trembling, and it goes once the
  middle of the body has left the map. It takes no spot from the badge of a place
  (`starmap-ways.test.mjs`).
- [x] In all three views, on a phone and a desktop, the text of a way and the mark where it leaves the
  level lie on no name, marker, badge or button, and on no ring of the keyboard cursor or the choice
  (`starmap-ways.test.mjs`).
- [x] In the overview, in all three views and on small maps too, the text of a way lies on neither the
  name of a system nor its number of places (`starmap-ways.test.mjs`).
- [x] In all three views no other way lies nearer to the text of a way than its own
  (`starmap-ways.test.mjs`).
- [x] In all three views a way runs through no name that has another free spot, and a name lies over the
  ways, the names of the systems in the overview too (`starmap-ways.test.mjs`).
- [x] No button lies on a marker or name of a level as it opens, and no filter chip while enough room
  stays, in all three views (`starmap-scene.test.mjs`, `starmap-steps.test.mjs`).
- [x] However many rows of chips lie over a small map, more than the root of a level has a place beside
  the buttons, in all three views (`starmap-scene.test.mjs`).
- [x] The faded edges follow the scroll position and the chips that come and go
  (`krt-scroll-cue.test.mjs`); an added chip and one with the keyboard focus come into view, one that is
  tapped does not move, and the focus stays in the row when a chip is taken away
  (`starmap-steps.test.mjs`).
- [x] A lone chip shows its whole text on one line on a phone (`StarmapE2eTest`).
- [x] At the end of the row on a phone, upright or sideways, the last chip's button and the reset can be tapped
  (`StarmapE2eTest`).
- [x] In *Schema* a badge at the root lies whole on the map, also before a way exists
  (`starmap-ways.test.mjs`).

### Loading and live update

#### REQ-MAP-013 — The objects load system by system from one cached catalogue

- An **overview** loads first: the systems with their counts, the jump connections, a checksum per
  system and how many points a measurement may have (REQ-MAP-001). Then the chosen system loads, and
  the others after it unasked.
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

- The map-object hint appears only when a catalogue checksum differs. Private material updates
  have a separate comparison (REQ-MAP-039). Only an authorised 3D view checks the effective
  revision and offers a refresh on change. A price-only sync raises neither hint.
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
  monitoring show only where the source states them. Below them stands the danger rating of
  REQ-TRADE-196.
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
- Bug and availability ratings stand beside them as REQ-TRADE-196 says.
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
  with place and age, chosen and written as in the list of REQ-MAP-024. An expired or unknown price is
  never the best, and neither price nor name of the commodity before stands there while the next one
  loads or fails.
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
  object stays whatever would hide it, and so does one a link names while measuring, until the member
  chooses again or leaves the level.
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
- Active filters show as removable chips and are counted on the filter button. *Alle
  zurücksetzen* restores the kinds' starting state and clears the rest.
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
  the age of the report. Expired prices and „Preis unbekannt" follow at the end, muted. An item filter
  lists the places whose shops sell it the same way, by the last reported price.
- A commodity ranks by its expected price (REQ-DATA-030). Where that is an average that reads
  differently from the last reported price, the row shows „Ø 1.080 aUEC", then „zuletzt 1.100 aUEC" and
  its age; otherwise it shows the one price. A line above the rows says what counts. An expired report
  stays below every other one, whatever its average. Decided by the owner on 2026-12-27.
- A place stands in the list once, with its best terminal. An item's price counts as expired after the
  days of REQ-MAP-018 (`starmap.shops.old-after-days`). The list covers all systems, whatever level is
  on screen, and names the systems that are not loaded.
- The filter starts empty on every visit and is not remembered.

**Acceptance**

- [x] A better but expired price stands below every price that is not expired.
- [x] The higher average leads, not the higher last reported price, and the row shows both
  (`StarmapOfferServiceTest`, `StoredMapOffersIntegrationTest`, `starmap-steps.test.mjs`).

#### REQ-MAP-025 — One place list is the result list and the text alternative

- Without a search it lists the area on screen, grouped by celestial body, in *Schema* the whole
  level, whatever part of the tree is on screen; with a filter the matches;
  with a search the hits of all systems.
- A body stands first in its own group, followed by its places, ordered by kind and then by name. A
  moon is a group of its own after its planet. The star and the places without a body stand first,
  under „Frei im System", the star in the lead.
- A system, planet or moon states how many places it holds; the number of a planet includes the places
  of its moons.
- Everything the map offers for a place works from the list by keyboard and screen reader. Places
  without a marker stand in it. In 3D it names a place on the far side „auf der Rückseite".
- When a part of the page changes, the keyboard focus stays on the same entry; of several same ones it
  is the one in the same place among them. The focus of an entry that is gone goes to the current entry
  or the part itself, never to a button that does something else, so a second Enter does nothing. A part
  that becomes empty hands it to the next control or to the area around the map. There Enter does
  nothing, and the next Tab leads to the map.
- A part that changes while a control in it is pressed changes only after the click, or when the press
  ends without one, and then shows the newest state (REQ-FE-038). What the click does refers to what was
  on screen: the flight, the route or the message its control stood for.
- There is one exception. Closing the details while the place has no row on screen puts the focus on the
  map, so Escape and the arrow keys go on from there. Enter then chooses what the map cursor stands on,
  which can open the details again.

**Acceptance**

- [x] In *Schema* the list names every place of a level that is higher than the map
  (`starmap-steps.test.mjs`).
- [x] A member selects a place, opens a tab, filters and measures without the drawing, by keyboard
  alone (`StarmapMeasuringE2eTest`).
- [x] A change of a part of the page puts the focus on no other button (`starmap-region.test.mjs`).
- [x] A press on a list that changes meanwhile still counts (`starmap-region.test.mjs`,
  `flight-on-map.test.mjs`, `route-on-map.test.mjs`, `starmap-focus.test.mjs`).
- [x] Trying something again hands the focus to the area around the map (`starmap-steps.test.mjs`,
  `starmap-focus.test.mjs`).

### Views and drawing

#### REQ-MAP-026 — The member chooses between *Aufsicht*, *Schema* and *3D*

- All three draw one scene (ADR-0482) and can do the same: selection, filters, stock and measuring. The
  map opens in *Aufsicht*; the browser remembers the last choice.
- A view keeps the direction and compresses the distance from the centre as `(d / dmax)^0.6`. *Schema*
  shows the tree of bodies and places without position or distance. Numbers are always real.
- Switching the view keeps level, selection, filters, layers and measurement. All views stand on the
  canvas colour.

**Acceptance**

- [x] Each acceptance scenario of selection, filter, stock and measuring passes in all three views
  (`starmap-steps.test.mjs`, `starmap-measure.test.mjs`).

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

#### REQ-MAP-029 — The map uses original graphics with one private 3D material option

- One symbol per kind of place, all in one light gray; the shape alone tells the kind. Orange marks
  the selection only. Status and department colours are not used for kinds.
- With generated graphics a planet is a disc in its `--krt-planet-*` tone, or its hash tone without one. A moon takes its
  planet's tone, muted; stars share one warm white. A body shown large becomes a surface of its type
  (REQ-P4K-118), rock without a type, with a ring in the tone, generated in the browser and seeded by
  its id. Every body has a light edge that reaches 3 : 1 against the canvas.
- Symbols, tones, generated surfaces and controls come from the design system. No Fan Kit asset or
  tracing is used. REQ-MAP-037 permits only the material of a 3D body to use private media.
  The same contrast, selection and accessibility rules apply with either material.

**Acceptance**

- [x] The kinds are told apart by shape under a grayscale filter and with forced colours.
- [x] A large body with generated graphics carries the same surface of its type on every visit.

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
- A path names every map object it passes. One without a marker of its own is a dot on the line; a view
  that leaves waypoints out (*Schema*) joins the ends instead. A way there and a way back run beside
  each other, and an arc bends over its body.
- Where a path leaves the level, a mark names the next level and leads there by tap, click or key.
  Where it enters the level, a mark names the level it comes from in the same way. The mark stands at
  the gateway; in *Schema*, when the gateway is not shown, at the nearest object of the way that is.
- Several signs on one way stand side by side in its middle, each kind once. Those of the way back give
  way to them, the ship standing first.
- A layer can keep objects shown whose kind is off, and say which places keep their names.
- The layers are the two of REQ-MAP-021, the measurement (REQ-MAP-008) and the trade route
  (REQ-TRADE-189).
- What another part of the app adds, such as the trade route, registers with the page before it starts
  and brings its layer, its section of the panel and its part of the address. The map does not know it.
- View, layers and star field share one menu on the map, whose button names the current view.

**Acceptance**

- [x] A test layer with a path, a badge and a sign appears in all three views without a change in
  them.
- [x] In all three views the signs of a way there and back cover none of each other
  (`starmap-ways.test.mjs`).
- [x] A path between two systems carries a mark at the gateway of either system
  (`starmap-ways.test.mjs`), also with the gateways switched off.

#### REQ-MAP-032 — The page has three arrangements

- **From 1200 px:** the place list on the left (300 px), the map, the details on the right (380 px).
- **768 to 1199 px:** one column on the right; the details replace the list, and closing brings it
  back.
- **Below 768 px:** the details are a sheet from below with three heights (head only, half, 82 %). The
  place list uses the same sheet, whose search stands in its head and shows at every height.
- While a measurement has points, the half-open sheet shows its first way and *Beenden* instead of the
  search. While the member searches there, so while the search has the focus or a term, search and hits
  take the place of the measurement. A hit that becomes a point ends the search, and the list shows the
  level of the point.
- The first way fits there without scrolling on a page from 667 px height and 375 px width, as long as it
  has no warning. With warnings, more ways or less room the measurement scrolls, and *Letzten Punkt
  entfernen* and *Beenden* stay in place below it.
- Where they would leave less than 48 px, so hardly one point, as on a phone held sideways or an upright
  one with little height, they scroll with the measurement instead, and the sheet stays half open for the
  map. A new point and the total then come into view within the measurement by themselves, unless the
  member scrolls or moves the focus there meanwhile; without room for both the point does. A point picked
  while the measurement is out of view, under a lowered sheet or a search, comes into view once it is back.
- The sheet itself does not scroll back when a point is picked from its list. The grip names the total
  while the list shows.
- The head and the tabs stay in place while three rows of 44 px fit under them; on a lower page the
  whole panel scrolls. It starts at its top when another place opens and at the least height.
- These widths are those of the page itself, not of the window, so a pinned navigation rail counts. The
  page is a size container and arranges itself by container queries (REQ-UI-009).
- A ship or drive whose name is too long for its field ends in an ellipsis.
- From 768 px on the measurement takes at most 60 % of the panel and scrolls. It fades at a cut upper or
  lower edge like the filter chips (REQ-UI-009), but not while its list of ships is open, which reaches
  beyond it.
- The map fills the window between the header and the pinned footer, on a phone the tab bar, and the
  page does not scroll. In a low window, where the footer follows the content (REQ-UI-009), the map
  reaches the lower edge and the page scrolls only to the footer. In a window too low for its least
  height the end of the map comes to lie above the footer or the tab bar. That least height is 288 px,
  and 208 px from 568 px width on. There the tools and the controls stand in one row, below 667 px
  width with words alone for the tools. Where the column of the controls does not fit, they lie side
  by side.

**Acceptance**

- [x] The page works on the six device classes of REQ-UI-009 without sideways scrolling.
- [x] On a phone of 812 and of 667 px height, the half-open sheet shows the first way and the end of a
  measurement, on a planet too; a point with the focus stands above the buttons, at 320 x 568 px as well
  (`StarmapMeasuringE2eTest`).
- [x] At 667 x 375 px the button measures the planet itself as the first or second point, with normal
  and reduced motion. Resetting the view to bring the planet back into the list keeps the first point
  (`StarmapMeasuringE2eTest`).
- [x] In windows of 667 x 270, 568 x 320 and 320 x 480 px the newest point shows between the grip and the
  lower edge of the sheet once the sheet stands at its top, and every button of the measurement can be
  pressed. After a link opens the planet, measuring it records that planet as the first point
  (`StarmapMeasuringE2eTest`).
- [x] The list of points stays where the member scrolls it while values are due, by keyboard as well
  (`starmap-measure.test.mjs`).
- [x] A long name of a ship or drive ends in an ellipsis (`StarmapPatternsTest`).
- [x] The measurement fades where it is cut (`krt-scroll-cue.test.mjs`).
- [x] On a tablet the fade gives way to the open list of ships (`StarmapMeasuringE2eTest`).
- [x] The search keeps its field while it is used, whatever the height of the sheet; a hit that became
  a point clears it, a refused one does not (`starmap-measure.test.mjs`).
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
  page, the stops of a route and the stop ratings (REQ-TRADE-188), the dashboard cards, and the admin
  pages *Lagerorte* and *Sternenkarte verwalten*. Not from selection fields, a mission's meeting point and
  other admin pages.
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
- Stock is cached nowhere (`no-store`, REQ-SEC-031). Every read that names a place, a shop, a commodity,
  an item or a ship type carries its id in the query string, on the page's addresses and on the
  backend's; a star system stands in the path, because the page reads every system anyway. No log line
  and no metric label names a member, place, search text, commodity, ship, ship type or stock.
- Reading the map changes nothing and records no audit event (REQ-AUDIT-001). Its one writing place,
  the step buttons of a running flight, follows the flight's rules (REQ-TRADE-194).

**Acceptance**

- [x] A signed-out request is sent to the login; an account without a unit opens the map without the
  block *Einheit*.
- [x] A member who has used up the 120 filter requests gets `429` with `Retry-After`.
- [x] The log of a read of a place, a shop, a commodity, an item or the drives of a ship type holds none
  of their ids (`StarmapControllerTest`, `MeasurementControllerTest`, `StarmapControllersMvcTest`), and
  the log of a call to the backend leaves the query string out (`WebClientLoggingFilterTest`).

#### REQ-MAP-039 — Budget and publish surface revisions by system

The binding [resource and lifecycle rules](../adr/0532-bind-surface-revisions-per-system.md)
apply to every tier, including optional channels. An administrator selects one standalone file.
The browser manages sequential transfers, total progress and recovery from a short interruption
at the confirmed offset. Activation always requires a separate, current preview confirmation.

- Limit intake to 512 MiB, at most 64 parts of 8 MiB each, 376 MiB of decoded PNGs and 1 GiB
  of inflated scanlines. Enforce the ADR's field, count, time, concurrency and storage ceilings.
  Reject the entire candidate on an invalid supplied channel. An omitted channel uses the
  specified fallback. Omission never deletes an existing body.
- Publish, roll back and remove complete selected sets atomically. Keep a single authorised
  generation per system, independent of the cached catalogue. Never mix revisions across
  colour, relief, masks and atmospheric profiles. A change to optics alone counts.
- Start with generated graphics. Require a compact frame before an eligible native upgrade.
  Apply the projection, hysteresis, deadline, memory and eviction rules of ADR-0532, deciding
  optical effects independently. Keep the compact frame if an upgrade fails.
- Keep the provider disabled until separate acceptance. The base map remains usable when
  disabled, on unsupported hardware, on a Build change or after withdrawal.

**Acceptance**

- [x] A reproducible multi-system workload above 400 MB decimal fits the input, image and
  framing budgets. Independently inflate the PNG rows and verify checksums
  (`SurfaceWorkloadTest`, `WorkloadPngTest`).
- [ ] Verify the same workload through the real intake with cancellation, bounds, isolation
  and resource accounting. Exercise activation, rollback, restore and disablement.
- [ ] Measure cold and warm first frames, interaction, tier transitions and resource disposal
  against both reference classes in ADR-0532. Verify private visual acceptance separately.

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

- A **measuring point** is a place, a Lagrange point or a celestial body that the map draws or lists
  (REQ-MAP-009). A star system is none.
- An object the map shows nowhere, because an admin hid it, the game hides it or the last import no
  longer has it, is refused with the same answer as an unknown id, so nobody learns that it exists.
- **A point that disappears while a chain is open** stays in the chain until the member acts. When a
  measurement is refused, or the changed objects are taken over (REQ-MAP-014), or a chain is restored
  after a reload, the page compares the chain with the objects it has just read again. A point that is
  missing there keeps its letter and its last name, is marked "nicht mehr auf der Karte" with *Punkt
  entfernen*, and has no marker; the line breaks off there. The sections at it show no value and no
  time, the total reads "unbekannt", and the page sends no request with it. The other sections keep
  their values. Removing the point joins its neighbours and measures again. A refusal while no point is missing is a failure
  (REQ-MAP-006).
- A measurement holds 2 to 10 points; `starmap.measure.max-points` can only lower the ten. The
  page takes the limit from the server and names it when it refuses a point. A stored chain with more
  points than the limit loses those beyond it, and the page says so. The way between two
  consecutive points is a **section**. Each section and the total show.
- A measurement lives in the browser tab. It survives a reload and a change of page and ends with
  *Beenden* or with the tab. It is not in the address of the map and is stored nowhere else.

**Acceptance**

- [x] An eleventh point is refused by the backend (`MeasurementControllerTest`).
- [x] An object the map does not show gets the answer of an unknown one (`MeasurementServiceTest`,
  `MeasurementControllerTest`).
- [x] A point an admin hides while the chain is open is marked, keeps the other sections' values and
  can be removed; the page sends no further request with it (`starmap-measure.test.mjs`).
- [x] An eleventh point is refused by the page (`starmap-measure.test.mjs`).
- [x] With a lower limit in the settings the page refuses the first point above it and names the limit
  (`StarmapServiceTest`, `StarmapControllersMvcTest`, `starmap-measure.test.mjs`).
- [x] A chain stored under a higher limit is cut down to the present one with a sentence, and no request
  carries more points (`starmap-measure.test.mjs`).
- [x] A reload keeps the chain; a new tab starts without one (`starmap-measure.test.mjs`).

#### REQ-MAP-002 — The distance of a section is the flown path

- The main value is the flown path of REQ-TRADE-010…012 and REQ-TRADE-029: around bodies over
  quantum-travel waypoints, through gateways between systems, and as an arc between two surface
  places of one body. The map draws the same path.
- The straight line shows beside it only where it differs within one system. Between systems there is
  none, since each system has a frame of its own.
- A section across systems names its gateways.
- Every distance carries "≈". Bodies turn in the game while the stored positions are fixed; a
  sentence at the end of the measuring panel says so, and a single section carries no note of its own.

**Acceptance**

- [x] A section past an obstructing planet carries the path over its waypoint and the straight line; one
  between two systems carries no straight line and names its gateways in order
  (`MeasurementServiceTest`).
- [x] The page shows both (`starmap-measure.test.mjs`).
- [x] The page says in German and English why a distance is approximate
  (`StarmapControllersMvcTest`).

#### REQ-MAP-003 — A celestial body is measured to its surface

- A section to a planet or moon ends at its surface, by the body radius of the P4K catalogue. From a
  place in its orbit this is the height, without a time.
- A body without a known radius is measured to its centre, marked estimated. The obstruction radius
  is never used as the body radius.
- A place is in the orbit of the body it belongs to (REQ-MAP-011); to any other body there is a time.
  Example: Everus Harbor to Hurston is a height, Everus Harbor to the moon Arial has a time.
- A star gives a distance only: to its surface, or to its centre, marked estimated, without a known
  radius. Example: Everus Harbor to the star of Stanton shows no time, whatever the ship.
- A place on a body's surface cannot be measured to that body. A ground place without a position
  counts as standing on the body whose position stands in for it (REQ-MAP-006). Example: an outpost on
  Arial is refused to Arial and measured to Hurston.
- Two points that share one position or orbit, because the own position of at least one is unknown,
  have an **unknown** distance and time, and so has the total. An unknown value is never shown as 0.
  Example: a station whose position is unknown and stands in by its planet reads "unbekannt" to that
  planet, and so do two such stations at one planet to each other. The estimate of 0 m between trade
  stops in one orbit (REQ-TRADE-010) stays as it is.
- A section without a time leaves the total without one; the other sections keep theirs. Example:
  Hurston, Everus Harbor, Port Tressler shows the time of the second section and no total time.

**Acceptance**

- [x] A station in orbit measured to its planet shows the height and no time
  (`MeasurementServiceTest`, `starmap-measure.test.mjs`).
- [x] Two points only a shared body or orbit places are unknown to each other, never 0 m apart
  (`MeasurementServiceTest`).
- [x] An outpost measured to its own moon is refused with the reason (`MeasurementServiceTest`,
  `starmap-measure.test.mjs`).

#### REQ-MAP-004 — The flight time needs a ship and leaves out start and landing

- The member picks one ship: from their own hangar, or from all ship types with a quantum drive,
  also those without cargo space. The effective drive follows REQ-TRADE-019 and can be changed.
  Another member's ship is refused like one that does not exist.
- Until then only the distance shows, with "Schiff wählen", and the path has the fewest crossings,
  then the shortest distance (REQ-TRADE-029).
- With a ship the path is the fastest for its drive. The time is the quantum jumps with their
  overheads (REQ-TRADE-011) plus the constant per jump tunnel (REQ-TRADE-013), labelled "ohne Start
  und Landung". A tunnel too small for the ship is closed (REQ-TRADE-031).
- The ship and its drive are remembered per browser (REQ-UI-017). A remembered ship that is gone, or
  a drive that no longer fits, is dropped before the first measurement.

**Acceptance**

- [x] A ship without cargo space can be chosen and gives a time (`MeasuringShipChoicesTest`,
  `MeasuringShipsTest`).
- [x] Only the member's own ships are offered and accepted (`HangarMemberShipsTest`,
  `MeasuringShipsTest`).
- [x] The time of a section equals the travel part of a trade-route leg between the same places with
  the same drive (`MeasurementServiceTest`).

#### REQ-MAP-005 — "Gemiedenes beachten" applies the avoided connections and systems

- The switch applies the two lists of the trade-route form (REQ-TRADE-029). It is always visible,
  starts off and is remembered per browser; while on it has a yellow frame and a hint.
- The form and the switch share the lists through the browser's storage: the key
  `trade_route_avoidances` holds `{ connections: [{ gatewayOrbitId, otherGatewayOrbitId }],
  starSystemIds: [] }`, read by `krt-route-avoidances.js`.
- On, a detoured section names the detour and its extra time, and the map shows a warning at it. A
  point the lists make unreachable reads "nicht erreichbar", never "unbekannt".
- Off, the fastest path the ship can fly counts.

**Acceptance**

- [x] With an avoided connection a section shows its detour and extra time only while the switch is
  on (`MeasurementServiceTest`, `starmap-measure.test.mjs`).

#### REQ-MAP-006 — A gap reads "unbekannt", a failure reads as a failure

- The rule of REQ-TRADE-010 holds for a measuring point as for a stop: without a position the
  station, city or outpost it lies in gives it, and the path ends there; else the moon, planet or orbit
  around it stands in, else the UEX orbit distance, both marked estimated. Without
  either the section is "unbekannt" with its reason, and so is the total; the known sections keep their
  values. Distance and time are judged separately.
- A failed calculation is shown as a failure with a retry, never as "unbekannt".

**Acceptance**

- [x] The body around a point without a position stands in for it, marked estimated
  (`MeasurementServiceTest`).
- [x] One unknown section leaves the others' values and makes the total unknown
  (`MeasurementServiceTest`).
- [x] A backend error shows the failure state and keeps the chain (`starmap-measure.test.mjs`).

#### REQ-MAP-007 — Measuring is a direct request that works whatever the trade-route switch says

- The backend computes a measurement in the request, without a route job, on the geometry `travel`
  keeps ready (REQ-TRADE-043), also while `traderoutes.enabled` is off. Only whether the map shows the
  points and the objects on the path is read from the database each time, so an admin's change counts
  at once on every replica: a point the map no longer shows is refused, an object on the path is no
  longer named.
- Every signed-in member may measure. A member has a budget of 60 measurements per minute
  (`starmap.measure.budget`, REQ-SEC-033), beyond it `429` with `Retry-After`; the last result stays
  visible with a note, and the page tries again after that time.
- Measuring changes no data and records no audit event (REQ-AUDIT-001).
- `basetool_starmap_measurements_total{outcome}` counts measurements by `complete`, `estimated`,
  `unknown`, `unreachable` and `failed`; `basetool_starmap_measurement_duration_seconds` times them in
  buckets from 50 µs to 10 s.
  Neither carries a member, place or ship (REQ-OBS-006).

**Acceptance**

- [x] With the trade-route switch off a measurement answers (`MeasurementControllerTest`).
- [x] The 61st measurement a member sends at once answers `429` with `Retry-After`
  (`SubjectRateLimitingFilterTest`, `MeasurementControllerTest`). The bucket refills evenly, one
  measurement a second (REQ-SEC-033).
- [x] A benchmark of ten points across systems is recorded before the budget is final:
  measured on 2026-12-23 over 300 random chains of ten places, each section into another of the three
  systems, on the 1,208 placed objects of the LIVE export, with a Ryzen 9 9950X3D whose cores other
  programs kept at 99 %. The backend's calculation without HTTP and database took:

  | Case | Median | p95 | p99 | Longest |
  | --- | --- | --- | --- | --- |
  | One ship, right after start | 0.21 ms | 2.21 ms | 6.84 ms | 86.9 ms (the first) |
  | One ship | 0.14 ms | 0.83 ms | 1.71 ms | 7.2 ms |
  | No ship | 0.11 ms | 1.61 ms | 3.62 ms | 7.8 ms |
  | One ship, Pyro–Nyx avoided | 0.18 ms | 1.89 ms | 2.83 ms | 7.2 ms |

  60 measurements a minute cost one member less than a second of one core, so the budget stays at 60.

#### REQ-MAP-008 — A measurement is started, extended and ended on the map or from the list

- **Start:** *Messen* on the map, or *Von hier messen* in the details of an object.
- **Extend:** while measuring, choosing a marker, a row of the place list or a search hit appends it;
  the last point can be taken back. Tapping a celestial body enters it; "… selbst messen" appends the
  body itself.
- **End:** *Beenden* or Esc. Esc closes an open list or menu and empties the search field first.
- A link to a place brings it into view without making it a point; it stays as a chosen object does
  (REQ-MAP-023).
- All of it works from the place list by keyboard and screen reader.
- The path is a white dashed line with lettered points, in all three views, its numbers real while
  the drawing is compressed. In the Schema a section is one line with its distance and time.
- A measuring point stays visible whatever filter or kind switch would hide it, and is never grouped.
  Up to 768 px, from two points on, only measuring points and celestial bodies keep their names.

**Acceptance**

- [x] A chain of three points is built, shortened and ended by keyboard alone
  (`StarmapMeasuringE2eTest`).
- [x] Esc ends the measurement from its own fields, and from the search field once that is empty
  (`starmap-measure.test.mjs`).
- [x] A measuring point stays drawn when a filter is set that does not match it
  (`starmap-steps.test.mjs`).

### Private 3D surfaces

#### REQ-MAP-037 — Members may view approved surfaces in the map

The owner authorises shared, protected processing of standalone `p4kx-starmap-surfaces` v1
packs for this Basetool installation ([ADR-0531](../adr/0531-private-starmap-media.md), #4682).
The decision covers compact and native colour, relief and its mapping, coverage, atmospheric
profiles and their render derivatives. Every one of them is private game media (REQ-P4K-033).

- Only an administrator may upload, inspect a candidate, activate, replace, roll back, remove or
  revoke it. An authenticated member may view only the effective material of a visible, active
  catalogue object in the matching LIVE Build. Membership alone grants no preview access.
  Every request checks access again. The pack cannot add a place or change a catalogue value.
- Show the private-use restriction and a link to the notices on the home page (REQ-UI-018) in
  admin preview and when showing imported detail. Identify authored, approximate and generated
  material. Do not claim that a map texture establishes geographic alignment or in-game lighting.
- Default to generated graphics. Require a separate production decision before enabling the
  importer or delivery. Stop reads and discard dependent resources on loss of access, withdrawal,
  disablement or change of Build. Apply the retention and removal rules in ADR-0531.
- Keep one scene (ADR-0482). Surface quality changes no position, scale, selection, marker, layer,
  search, measurement, route or keyboard action. Aufsicht, Schema and the accessible list retain
  the same information and actions without requesting any surface resource.

**Acceptance**

- [ ] An administrator can preview privately. A member can see active detail only. Signed-out
  requests, connected apps and external consumers cannot retrieve any of the material.
- [ ] Revocation ends delivery, drops resident derivatives and leaves the generated map usable.
  A restore cannot re-enable a withdrawn revision.

## Out of scope

- Notes at places ([#4346](https://github.com/krt-profit/basetool/issues/4346)).
- The live positions of units ([#2828](https://github.com/krt-profit/basetool/issues/2828)).
