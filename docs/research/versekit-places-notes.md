# Places and notes in VerseKit today

> **Doc type:** Research note — a snapshot of findings, not a spec and not a decision. Collected
> 2026-12-22 for [#4342](https://github.com/krt-profit/basetool/issues/4342).
>
> **Read:** VerseKit `main` at commit [`620113ee`][vk] of 2026-12-22, titled "VerseKit 5.13.0"; the
> newest release was v5.12.1. Basetool at `210fb6286`. The code was read, not built or run.
> Conclusions drawn here rather than read in a source are marked *Inference*.

## 1. Answer

- **Key of a place: its English display name**, trimmed and compared in lower case. In the exchange
  it sends `{name, uex}`. The `guid` that the location list now carries is dropped on reading; only
  a loaner's location is sent back with its `guid`.
- **Starmap: nothing stored beyond names.** VerseKit has no map, no positions and no starmap
  objects with their identity. It does not call the starmap domain of the catalogue exchange.
- **No note at a place exists.** There is a local "Notes" page of free memos, never shared and never
  synchronised, and there are single note fields on org-stock entries and bank requests, which do
  go through the exchange.
- **Writers already follow the rules a note family needs**: base version per row, per-op results,
  refetch on `VERSION_CONFLICT`, tombstones and an `Idempotency-Key`. Whether the key survives a lost
  answer differs by area, and no writer merges text.

**Premises corrected.** Job orders are read-only in VerseKit; it writes blueprints, own stock, ships
with loaners, refinery orders, org stock and bank requests. And the catalogue delivers starmap
objects (REQ-CATX-026), but VerseKit does not read them.

## 2. Places

### 2.1 Where places come from

| Use | Source | What is kept | Key |
|---|---|---|---|
| Storage places | UEX `terminals`: station, city and outpost names ([places.rs][places]) | names only, UEX ids dropped | name |
| Storage places from the game | `LandingZoneInventory` → `StarMapObject` ([storage_places.rs][storage]) | English names; the GUID is used for the lookup only | name; equal names count once |
| Places the player adds | typed by the player ([places.rs][ownplaces]) | `{name, system?}` in a local file | name |
| Location row of the overlay | every `StarMapObject` ([place_names.rs][placenames]) | record name → English name | record name, lower case |
| Mining locations | `starmapObjects` of the embedded p4kx ([places.rs][mining]) | name, system, kind, deposits; no GUID | name |
| Trade routes and selling | UEX ([routes.rs][routes], [selling.rs][selling]) | terminal id, names, ready-made distance | UEX terminal id |

The extraction sees starmap GUIDs in three of these rows, but no place is written out with its
GUID. No position or coordinate field of a place was found, and trade distances come from UEX.
The current place is read from `Game.log`. A player-made place has a name and a system, no note.

Because a name is the key, two places with one name are one place. The maintainer names this as a
known gap to be closed with a later migration ([VerseKit #19][vk19]).

### 2.2 Places in the exchange

- `GET /catalog/locations` is read at most once an hour and held in memory by lower-case name; the
  reader takes `name` and `uex` and **leaves `guid` out** ([feed.rs][locations]).
- Own stock is matched by material, place name, quality and stolen marker. A place the Basetool does
  not know stays local and is shown as such; none is ever created ([stock_sync.rs][stockrules]).
- A ship's location goes back unchanged as `name` and `uex` ([ship_sync.rs][shiploc]). A loaner's
  goes back as `name`, `uex` and `guid`, the one place a starmap GUID is echoed
  ([loaners.rs][loaners]).
- The only catalogue routes called are `catalog/resolve` and `catalog/locations`. VerseKit asks for
  no catalogue scope ([scopes.rs][scopes]).
- [VerseKit #20][vk20] (open, unanswered) tells the client that `catalog/locations` will need
  `exchange.catalog.starmap.read` after a transition ending 2027-03-21, and that members then sign
  in again. The domains the maintainer asked for in [VerseKit #13][vk13] do not include the starmap.
- The vendored contract copy is tag v1.30.0. Its `location-ref` knows `guid`; it holds no schemas of
  the starmap domain ([README][contract]).

On the Basetool side, `location-ref` names a **warehouse location**, not a starmap object: `uex.kind`
is only `CITY` or `SPACE_STATION`, and any place without a warehouse location is `LOCATION_UNKNOWN`
([REQ-XCH-018][xch], [schema][locref]). `catalog/resolve` has no kind for starmap objects.

## 3. Notes

### 3.1 The local "Notes" page

| Aspect | Finding ([memo.rs][memo], [format.rs][memoformat]) |
|---|---|
| Storage | one local JSON file; also part of the backup |
| Fields | text, edit time, formatting, kind (text or checklist), checklist items, display settings of the overlay |
| Identity | position in the file; a small local number once a memo was shown over the game |
| Title | the first non-empty line; no field of its own |
| Length | no limit on the text; a checklist has at most 200 items of 400 characters |
| Formatting | plain text plus separate ranges: bold, italic, underline, strike, bullets, numbers, table. No Markdown, no HTML |
| Place, author, tag, version | none |
| Sharing, sync | none found |
| Concurrent edits | main window and overlay re-read the file under a lock; the last writer wins per memo |

The "farm notes" are a shopping list of goods and amounts, not text ([notepad.rs][notepad]).

### 3.2 Texts that go through the exchange

| Text | Direction | Length | Behaviour |
|---|---|---|---|
| Note of an org-stock entry | read, write | reads up to 2000; no check found before sending, while the contract allows 1000 | op `note` with the entry's `version`; blank clears it; single-line field ([orgstock.rs][orgnote]) |
| Note and justification of a bank request | read, write | 500, checked before sending | a correction replaces all fields and carries `version` ([bank.rs][banknote]) |
| Demand comment, job-order comment | read only | demand: up to 2000 | shown as plain text |

All are one text on a row that exists for another reason. None is a list of notes with authors.
Org-stock and bank data stay **in memory only, for at most seven days** ([orgstock.rs][orgmem],
[bank.rs][bankmem]).

## 4. How VerseKit writes

### 4.1 Base version and conflicts

| Area | Base | On a difference |
|---|---|---|
| Own stock | `expectedQuantity` from the last common state | changed on both sides: the player decides; `override` only on that choice ([stock_sync.rs][stockrules]) |
| Ships | `version`, and `orgUnitVersion` apart from it | values the client does not know or edit go back as received; removals need the player's word ([rules][shipver], [versions][shiploc]) |
| Loaners | `version`, `orgUnitVersion` | per row ([loaners.rs][loaners]) |
| Refinery | `versions.gameData` | own client key, stored before the create ([refinery_sync.rs][refinery]) |
| Org stock | `version` of the entry in every op | the page refetches after every send; the next try names the new version ([org_stock_page.rs][orgpage]) |
| Bank request | `version` | reported as outdated; the member looks again ([bank.rs][bankheld]) |
| Blueprints | set membership | missing never means deleted; removed on the other side is a conflict for the player ([blueprint_sync.rs][blueprints]) |

The shared rule is written in the stock sync: `VERSION_CONFLICT` is solved by fetching, never by
repeating blindly. No area merges two versions of a text.

### 4.2 Idempotency

Every change set carries a fresh UUIDv4 as `Idempotency-Key` ([connection.rs][idem]). What happens
when the answer is lost differs:

- **Ships and refinery**: the key is stored with a hash of the body and reused until an answer
  comes, also after a restart ([area_support.rs][kept]).
- **Bank**: the page holds the write and its key in memory until a clear answer
  ([bank.rs][bankheld]).
- **Blueprints, stock sync, org stock**: every send gets a new key ([feed.rs][sendset]). For edits a
  stale base protects against doubling. *Inference:* a create without a base, such as an org-stock
  `book-in`, could be booked twice when the answer is lost and the member sends it again.

Two comments in VerseKit assume that the Basetool keeps answers for 24 hours ([pacing.rs][pacing],
[stock_split.rs][split]). REQ-XCH-020 says one hour ([spec][xch]).

### 4.3 Reading, pacing and mass changes

- Feeds are read as a snapshot, then by cursor with tombstones; `CURSOR_EXPIRED` leads back to the
  snapshot ([area_support.rs][pull]).
- A pass runs at start, 20 s after an own change and otherwise every 300 s ([schedule.rs][schedule]).
- A refused, unchanged op is not sent again for 24 hours unless the member asks. `Retry-After` stops
  all sending ([pacing.rs][pacing]).
- `MASS_CHANGE_CONFIRMATION_REQUIRED` holds the route until the member confirms ([hold.rs][hold]).
- Each area implements one `Area` interface; an *isolated* area fails without stopping the others
  ([sync.rs][area]). A new family is a further area, off by default like the rest.

## 5. What this means for place notes

All of this is *inference* for [#4354](https://github.com/krt-profit/basetool/issues/4354).

1. **Name the place by the `guid` of the starmap object**, not by `location-ref`: planets, moons and
   outposts without a warehouse location have none, and a name is ambiguous.
2. **VerseKit has no list of place GUIDs to join on.** Either it starts reading the starmap domain, or each note
   row also carries the place's name, type, system and parent for display. The second lets it show
   notes without a map; writing a note at a place without notes still needs a list to pick from.
3. **Give each note its own opaque `id` and `version`**, with create, update and delete as separate
   ops. A note family differs from today's texts by having several notes per place and an author.
4. **Make a create safe to repeat** by a client-made key stored with the note, as refinery orders
   have. The one-hour window of the `Idempotency-Key` alone does not cover a client that was closed.
5. **On `VERSION_CONFLICT` refetch and keep the typed text**, then let the member decide. VerseKit
   has the refetch; showing both texts would be new.
6. **Send a tombstone when a note becomes invisible** to the member, as for a deletion; VerseKit
   already removes rows that way.
7. **State one maximum length in the contract and refuse longer text.** Today's limits are 500, 1000
   and 2000. Plain text is the safe format: VerseKit has no Markdown renderer in its notes and would
   show the markup.
8. **Say whether a blank text deletes.** In the org stock blank clears the note; with a delete op a
   blank note is better refused.
9. **The org-stock page is the nearest pattern**: shared data, read into memory, written by a
   member's click. The two-way file sync of the own stock does not fit, and the local memos should
   not be mixed with org notes.
10. **New scopes mean a new sign-in** for each member, and VerseKit asks only for scopes that the
    Basetool has released, since an unknown one can fail the whole sign-in ([scopes.rs][scopes]).

## 6. Not established

- Whether the maintainer plans a map, place notes or use of the starmap domain. No issue among #1 to
  #20 mentions a map or notes.
- Whether unpublished work exists. Only the public repository was read.
- Whether an over-long org-stock note is caught anywhere in the client; no check was found.
- How the writers behave against a real server. The findings rest on code and its comments.

[vk]: https://github.com/Xharig/VerseKit/tree/620113ee70f01ac235a53a09f91f095591acb00e
[vk13]: https://github.com/Xharig/VerseKit/issues/13
[vk19]: https://github.com/Xharig/VerseKit/issues/19
[vk20]: https://github.com/Xharig/VerseKit/issues/20
[places]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/places.rs#L18-L84
[ownplaces]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/places.rs#L127-L197
[storage]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-gamedata/src/storage_places.rs#L18-L83
[placenames]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-gamedata/src/place_names.rs#L18-L68
[mining]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-gamedata/src/places.rs#L543-L550
[routes]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/routes.rs#L262-L293
[selling]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/selling.rs#L421-L460
[locations]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/feed.rs#L291-L317
[stockrules]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/stock_sync.rs#L18-L41
[shiploc]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/ship_sync.rs#L632-L773
[shipver]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/ship_sync.rs#L18-L50
[scopes]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/scopes.rs
[contract]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/tools/basetool-vertrag/README.md
[memo]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/memo.rs#L18-L182
[memoformat]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/memo/format.rs#L18-L67
[notepad]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/notepad.rs#L18-L23
[orgnote]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/orgstock.rs#L1042-L1054
[orgmem]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/orgstock.rs#L29-L58
[banknote]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/bank.rs#L721-L781
[bankmem]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/bank.rs#L22-L25
[bankheld]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/bank.rs#L783-L834
[loaners]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/loaners.rs#L100-L116
[refinery]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/refinery_sync.rs#L214-L279
[orgpage]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-ui/src/org_stock_page.rs#L835-L892
[blueprints]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/blueprint_sync.rs#L18-L39
[idem]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/connection.rs#L739-L769
[kept]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/area_support.rs#L197-L250
[sendset]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/feed.rs#L320-L345
[pull]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/area_support.rs#L138-L195
[pacing]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/pacing.rs#L18-L50
[split]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/stock_split.rs#L443-L448
[schedule]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/schedule.rs#L18-L36
[hold]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/hold.rs#L18-L51
[area]: https://github.com/Xharig/VerseKit/blob/620113ee70f01ac235a53a09f91f095591acb00e/crates/versekit-core/src/basetool/sync.rs#L213-L238
[xch]: https://github.com/krt-profit/basetool/blob/210fb62868674ada35685ada2cd4c91a49578747/docs/specs/external-exchange.md
[locref]: https://github.com/krt-profit/basetool/blob/210fb62868674ada35685ada2cd4c91a49578747/ingest/src/main/resources/exchange/v1/schemas/location-ref.schema.json
