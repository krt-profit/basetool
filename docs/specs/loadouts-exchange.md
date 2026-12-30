> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-12-29.
> **Owner area:** LXCH · **Related ADRs:** [ADR-0495](../adr/0495-loadouts-are-a-resource-of-their-own-on-the-exchange.md),
> [ADR-0216](../adr/0216-the-exchange-api-is-a-separate-contract-on-the-ingest-gateway.md),
> [ADR-0219](../adr/0219-the-exchange-contract-grows-additively-under-a-path-major-version.md),
> [ADR-0494](../adr/0494-shared-loadouts-are-live-and-one-module-owns-every-share-code.md)
> **Status:** Implemented in [#2821](https://github.com/krt-profit/basetool/issues/2821) for the loadouts
> of [#2820](https://github.com/krt-profit/basetool/issues/2820). The decisions follow the wayfinder map
> [#4316](https://github.com/krt-profit/basetool/issues/4316). Client approval and grants follow the release.

# Loadouts on the exchange

## Context & goal

Members keep loadouts in a connected application such as VerseKit and want them in step with the
Basetool. This file is the home of loadouts on the exchange. What a loadout is, who sees one and how
sharing works stays in [`hangar-loadouts.md`](hangar-loadouts.md); the gateway, the registry, the feeds and
the error contract stay in [`external-exchange.md`](external-exchange.md).

- **A client writes only what it changes.** Nothing it does not name is touched.
- **A client gets no computed values.** It computes by p4kx's contract.
- **Without a loadout scope a client learns nothing about loadouts,** not through a trade route either.

VerseKit, the first client, accepted this contract unchanged on 2026-12-24.

## Requirements

### Access

#### REQ-LXCH-001 — Loadouts are a resource of their own

A loadout belongs to a ship or a loaner and names it by `shipId` or `loanerId` (REQ-XCH-017, REQ-XCH-058).
It is no field of the ship. Paths are below `/exchange/v1`:

| Route | Scope | Does |
| --- | --- | --- |
| `GET /me/loadouts` | `.read` | snapshot, or the changes since a `cursor` |
| `GET /me/loadouts/{id}/resolved` | `.read` | the full view of one loadout |
| `POST /me/loadouts/changes` | `.write` | a change set |
| `GET /me/loadouts/{id}/notes` | `.notes` | the notes of one loadout |
| `POST /me/loadouts/{id}/notes/changes` | `.notes` | sets and deletes notes |
| `POST /me/loadouts/{id}/share`, `POST /me/loadouts/{id}/share/end` | `.share` | creates or ends the share |
| `POST /share-codes/open` | `.read` or `exchange.traderoutes.plan` | opens a code of either kind |
| `POST /me/loadouts/take-over` | `.write` | copies a shared loadout onto an own ship |

- An administrator acts as a plain member (REQ-XCH-009).
- **Not on the exchange:** other members' loadouts from a mission or unit, the choice for a mission,
  „Wert stimmt nicht", reporting a share, and everything only an admin may do.
- There is no switch of its own: the exchange's switch and the grants are the gates.

**Acceptance**

- [x] Every route is listed in `ExchangeRoutes` and the frozen seam with its method and scope.
  *`ExchangeRelaySeamParityTest`*
- [x] An id of another member's loadout or ship answers like an unknown one, and its row is never locked.
  *`ExchangeLoadoutControllerTest`, `ExchangeLoadoutWriteControllerTest`*

#### REQ-LXCH-002 — Four scopes, each with its consent line

| Scope | Granted only with | Consent line (DE) |
| --- | --- | --- |
| `exchange.loadouts.read` | `exchange.hangar.read` | „Deine Loadouts lesen, auch wie du an die Teile gekommen bist (Pledge eingeschlossen), und in deinen Handelsrouten und Flügen sehen, mit welchem Loadout gerechnet ist" |
| `exchange.loadouts.write` | `exchange.loadouts.read` | „Deine Loadouts anlegen, ändern und löschen" |
| `exchange.loadouts.notes` | `exchange.loadouts.read` | „Deine privaten Notizen zu Loadouts lesen und ändern" |
| `exchange.loadouts.share` | `exchange.loadouts.read` | „Deine Loadouts per Freigabecode teilen und Freigaben beenden" |

- The registry refuses a grant without its partner.
- **Without `.notes`** no field tells that notes exist. **Without `.share`** a client sees whether a
  loadout is shared, but not the code.
- `exchange.hangar.*` gives nothing of this. No client gets a scope before its approval amendment
  (REQ-LXCH-012).

**Acceptance**

- [x] The four scopes exist in the registry, the realm, the consent screen (DE/EN), the admin client page
  and the application form; no client is granted them.
  *`ExchangeCapabilityPublicationTest`, `ExchangeRelaySeamParityTest`,
  `AdminExchangeRegistryControllerTest`, `AdminExchangeClientsPageControllerMvcTest`; only the
  sandbox's throwaway client holds them, as `SandboxSeedCapabilitiesTest` asks.*
- [x] A client with every scope but `.notes` finds no difference between a loadout with and without
  notes. *`ExchangeLoadoutControllerTest`*

### Reading

#### REQ-LXCH-003 — The feed carries what is stored, with a status per entry

`GET /me/loadouts` is a snapshot and feed as REQ-XCH-013 describes, with at most 100 loadouts a page. An
entry carries:

- the ship or loaner, the name, the Erkul link, the paint and the Build;
- the slot entries: path, item or empty, acquisition, blueprint and qualities. An absent quality means
  500 (REQ-LOADOUT-007);
- the weapon assignment, only where the member set one;
- the three counters: name and link, slots with paint and assignment, and the ship's active mark;
- whether it is active, shared or dormant, and `externalId` for the calling installation;
- with `.notes`, the number of notes and a revision that changes with each of them;
- with `.share`, the code of a running share.

Each entry and the paint have a **status**: fits, unverified, slot gone, no longer fits, or item
retired. In a dormant loadout nothing is judged, so nothing has a status. A loadout comes again in
the feed when a status changes, and when the active mark, a share or its dormancy changes. A status
changes with an import, and when the catalogue starts or stops offering an item outside one: an admin
hides it or offers it again, a review or a merge decides, or an SC Wiki or UEX sync drops it or lists it
again. Each such change names a loadout once and refreshes its owner's open pages.

**A loadout saved while such a change is open is compared again after the commit.** The change cannot see
it, and does not lock every loadout for it. It notes in its own transaction what it judged
(`loadout_status_recheck`): the slot counter of each loadout, and the items concerned unless it was an
import. Right after the commit `LoadoutStatusRechecks` compares in a transaction of its own, writes the
feed entries and removes the note in the same one. A failure never touches the change and leaves the note.
The job `loadout_status_recheck` repeats it every five minutes
(`app.loadouts.status-recheck.interval`), each note on its own. A note is claimed with `SKIP LOCKED`, so
two instances never do the same one. `LoadoutStatusRecheckWaiting` fires when a note has waited longer than
30 minutes (REQ-OBS-030).

**A patch change that clears an active mark leaves the loadout.** A ship that a wipe takes takes its
loadouts along (REQ-LOADOUT-019); their tombstones name the patch change, and a client may keep a
copy of its own.

**Acceptance**

- [x] An import that makes one entry stale brings that loadout into the next delta and no other.
  *`LoadoutConditionsTest`, `ExchangeLoadoutControllerTest`*
- [x] A loadout saved while an import runs is announced. *`LoadoutConditionsTest`,
  `LoadoutImportWindowTest`*
- [x] A comparison that failed is made up for by the next run, writes its feed entry once and removes the note
  with it; a note that keeps failing stays, holds no other back and makes the run a failure.
  *`LoadoutImportWindowTest`*
- [x] An item that starts or stops being offered outside an import names every loadout that holds it, once,
  and no other. *`LoadoutItemSelectabilityTest`, `LoadoutItemSyncTest`*
- [x] A patch change that clears an active mark brings the loadout into the feed, and the tombstone of
  one that went with its ship names the patch change (REQ-XCH-013). *`ExchangeLoadoutControllerTest`*
- [x] A note write reaches the feed of a client with `.notes` only. *`ExchangeLoadoutControllerTest`*

#### REQ-LXCH-004 — The resolved view shows every slot with the part that counts

`GET /me/loadouts/{id}/resolved` answers for one loadout every offered slot (REQ-LOADOUT-029) with the
part that counts, each factory part standing in with its reason, and the resolved weapon groups.

- A slot's name comes as building blocks: `slotKind`, position codes and a number. The client words them
  itself. The position codes are the position words of REQ-LOADOUT-030 in the order of the port name.
  The number counts from 1 in game order where slots below one parent share kind and positions; a slot
  without an equal has none.
- It carries no computed value. Values can be added later without a break.
- A slot that shares its path with another is in the view and says that no entry can name it.
- A dormant loadout has no resolved view: the route answers `409 LOADOUT_DORMANT`. A loadout the member
  does not have answers `404 NOT_FOUND`, whether unknown or another member's.

**Acceptance**

- [x] The parts equal those of the editor for the same loadout (REQ-LOADOUT-024).
  *`ResolvedLoadoutServiceTest`, `ExchangeLoadoutControllerTest`*

#### REQ-LXCH-005 — The catalogue says which ports can be set

The ports of the catalogue domains `loadouts` (REQ-CATX-025) and `items` (REQ-CATX-013) carry
`slotKind`. A port without it is not offered, so a client knows beforehand what it may write.

**Acceptance**

- [x] A write to a port is refused with `SLOT_NOT_OFFERED` exactly when the catalogue gives it no
  `slotKind`. *`ExchangeLoadoutWriteControllerTest`*

### Writing

#### REQ-LXCH-006 — A change set names only what it changes

`POST /me/loadouts/changes` runs through the same runner as the other change sets, with an
`Idempotency-Key` and `dryRun`:

| Op | Does | Counter it sends |
| --- | --- | --- |
| `link` | attaches a client's loadout (`externalId`) to one on the server | – |
| `create` | a new, inactive loadout, slots included | – |
| `update` | name and Erkul link | name and link |
| `slots` | sets, empties or resets the named slots; paint; weapon assignment | slots |
| `activate` | marks one loadout of the ship active, or none | the ship's active mark |
| `delete` | deletes the loadout with its notes and share | name and link, and slots |

- Slots an op does not name stay as they are, stale ones included.
- The state after the op is judged by the rules of the web (REQ-LOADOUT-005, REQ-LOADOUT-007,
  REQ-LOADOUT-010). **One refused slot refuses the whole op,** which names every slot concerned.
- **An op is decided when it runs,** on what the earlier ones left. An op that finds what it asks for is
  `unchanged`, and so is the `delete` of a loadout of the member that is already gone. A dry run writes
  as well and is rolled back, so it answers what the write would.
- A malformed op, such as one that names a slot twice, refuses the whole set with `400`.
- **The lock order is that of a ship's writes** (REQ-HANGAR-036): the loaner-grants lock, shared and waited
  for at most 1.5 s, then the member's loaner lock, then the ships the set touches in ascending order of the
  ids, then the active marks of those ships in the same order. A patch change's reset takes the marks without
  their ships (REQ-LOADOUT-023), so only one order for both keeps them from a deadlock. A set with a `create` or a `delete` takes the first two before the mass-change guard counts and
  before a `create` looks for its `externalId`, so two such sets of a member run one after the other. Any
  other set takes the ships and marks alone. Each ship is waited for at most 1.5 s as well. Past the
  bound for the loaner locks or for a ship the set answers `409 HANGAR_LOANERS_BUSY` and changes nothing.
- **After the marks a set holds every item its ops name,** in one statement in ascending order of the ids. A
  catalogue merge locks its two items in that order (REQ-LOADOUT-020) and gives way to a write it has to wait
  for (REQ-DATA-034). The set waits at most 1.5 s for its marks and items together, since it keeps the
  member's ships locked meanwhile; one that meets several held rows can wait that long for each. Past that, as
  during a P4K import, it answers `409 PESSIMISTIC_LOCK` and changes nothing.
- Moving an entry has no op: a client sets the target and resets the source.
- A first sync links before it creates, as for ships (REQ-XCH-017). It may span several sets, and then
  links across all of them before it creates. It never sets the active mark.
- Creating a loadout again that a wipe took needs `override`, like one deleted elsewhere.
- A set holds at most 100 ops and 2,000 slot changes, and costs one unit of the daily quota. A set of
  that size takes about 25 SQL statements per op, however many slots an op changes, and four such sets at
  once each finish within the gateway's 30 s read timeout (`ExchangeLoadoutLimitsTest`).

**Acceptance**

- [x] An op on one slot leaves a stale entry in another slot as it is.
  *`ExchangeLoadoutWriteControllerTest`*
- [x] An op with two refused slots names both and writes nothing; the rest of the set still applies.
  *`ExchangeLoadoutWriteControllerTest`*
- [x] A first sync against existing loadouts creates no duplicate. *`ExchangeLoadoutWriteControllerTest`*
- [x] Two sets at once that create under one `externalId` refuse one op, not its set.
  *`ExchangeLoadoutGuardTest`*
- [x] A set locks the marks of its ships in ascending order of the ids, whatever the order of its ops, and
  never the mark of another member's ship. *`ExchangeLoadoutLockOrderTest`*
- [x] A set sent again after its answer was lost creates and changes nothing twice (REQ-XCH-020).
  *`ExchangeLoadoutWriteControllerTest`*
- [x] A set that names two items of a merge, the one the merge locks last first, waits for the merge and then
  writes both loadouts. *`ExchangeLoadoutItemRaceTest`*
- [x] A set behind a merge refuses the op that names the retired item and stores the others.
  *`ExchangeLoadoutItemMergeTest`*
- [x] A set whose item or active mark stays locked is refused after 1.5 s with `409 PESSIMISTIC_LOCK`, stores
  nothing and frees the ships; sent again once the row is free, it is stored.
  *`ExchangeLoadoutItemMergeTest`*

#### REQ-LXCH-007 — Notes are read and written on their own

- `GET …/notes` answers the notes of one loadout, those of gone slots included, each with its version.
  `POST …/notes/changes` sets and deletes them, version-checked, for slots without an entry as well.
  A set holds at most 100 ops and costs one unit of the daily quota. Every set takes the locks of
  REQ-LXCH-006 before the guard counts.
- A note's text never enters the journal, the audit or a log. A note write leaves no audit row
  (REQ-LOADOUT-046).
- **Accepted risk:** a client with `.notes` can overwrite every note, and nothing brings the text back.

**Acceptance**

- [x] After a note was written and deleted by a client, its text is nowhere but in backups.
  *`ExchangeLoadoutNoteControllerTest` searches every text column of the database.*

#### REQ-LXCH-008 — Loadout writes can be undone, notes and shares cannot

- Loadout writes are journaled for 90 days as resource `LOADOUT` and undone as REQ-XCH-022 says, deletes
  included. A deleted loadout comes back without its notes and its share.
- An undo puts a loadout back as it was, stale entries included and without an item the catalogue lost,
  which the member's answer names (REQ-LOADOUT-019). It skips as `CHANGED_AFTERWARDS` a loadout whose name,
  link, slots, paint or assignment changed since, whose name or place on the ship is taken, and a mark set
  since; as `GONE` one whose ship is gone or whose state the journal cannot read. A missing
  or null version is unreadable. It cannot stand in for version zero or establish that a
  loadout or note belongs to the client. A missing previous loadout is valid only on creation,
  a missing result only on deletion. A note creation must begin at version zero.
- **Ships are set back first, then their loadouts, then the active marks.** An undo locks the ships of the
  loadouts it sets back at its start, in the ascending order of REQ-LXCH-006. When it sets a ship or a
  loaner back, it locks every ship of the member and then their mission units, since the end of the undo can
  end or change any loaner. The marks of the locked ships follow in the same order.
- **An undo takes the locks that are not rows first:** the member's undo lock (REQ-XCH-022), then the
  Profit hierarchy's shared lock when it ends shares or sets stock, shared stock or refinery orders back
  (REQ-PATCH-065), then the member's sharing lock (REQ-LOADOUT-042) when it ends shares. While it waits for
  one of them it holds no item, so it keeps no merge and no import away.
- **After the hierarchy an undo waits at most 1.5 s for each further lock,** since a patch change waits for
  the undo and every order write behind the patch change. Past that, as during a P4K import, the member's undo
  answers `409 PESSIMISTIC_LOCK`, or `409 HANGAR_LOANERS_BUSY` for the loaner locks, and nothing is taken back.
  An administrator's run tries the member again (REQ-XCH-034).
- **Then an undo holds the items it can write once, before every other row:** those of the loadouts that can
  return and those of the personal and shared stock it sets back, in one statement by id. A change
  set holds its items after its ships instead (REQ-LXCH-006). The two orders never wait for each other,
  since both only keep a merge away. A merge that waits for an undo or a change set gives way and is tried
  again, so both go on beside it but for the narrow case REQ-DATA-034 names.
- **An undo moves nothing to the item another was merged into.** A loadout that names the item at the
  merge follows it to the item that stays (REQ-LOADOUT-020), so an undo leaves it alone as
  `CHANGED_AFTERWARDS`, even one the client only renamed; a loadout the client created stays, and a
  ship it created stays with it as `HOLDS_OWN_LOADOUTS`. A loadout that comes back from the journal
  returns without the part. Stock is left alone as `GONE` or `CHANGED_AFTERWARDS`, named by the
  item or material that stays.
- **An undo locks the refinery orders it sets back before any stock row or ship,** after the items, since a
  patch change takes stock and ships under the exclusive hierarchy lock (REQ-PATCH-065).
- **The loadouts of a ship are set back together:** first the client's own go, then the others return in the
  reverse order of its writes. Names that went from one loadout to another go back, swapped ones included.
  A loadout that finds its name or place taken stays as it is, and so does each one that waits for it.
- **The active mark is journaled on its own and set back last,** to the recreated loadout when the marked
  one was deleted. The client's own delete of the active loadout and its own retype of the ship are no change
  by someone else. A retype journals the mark it clears, so the mark returns with the ship's type; one the
  member set since stays. Whether a deleted loadout returns active is taken from its delete, not from the
  client's first write to it, so a mark the member set or cleared in between counts.
- **When the earlier active loadout does not return, the client's mark goes as well.** No loadout of the ship
  is active then, and the answer names the mark as `ACTIVE_LOADOUT_GONE`. That is a change like any other: the
  member's pages refresh, an administrator's undo sends its notice, and a later undo does not find the mark
  again.
- **Undo protects the member's work on retained ships.** A ship the client created stays as `HOLDS_OWN_LOADOUTS`
  while it holds a loadout or note the client did not create, or that someone else changed since. A loadout
  the client created stays as `CHANGED_AFTERWARDS` while it has such a note.
  For a retained loadout, the label and equipment counters must match between successive
  writes in the undo period and from the last write to the stored loadout. An intervening
  edit by the member or another client leaves the loadout as `CHANGED_AFTERWARDS`, even if
  the client edited it again. A note belongs to the client only if it created the note
  and each later write found the preceding note version. An intervening note edit protects
  the loadout the client created and keeps the latest text. A ship the client created for
  this work stays as `HOLDS_OWN_LOADOUTS`. The active mark is checked separately.
- **The loaners are brought in line once, after the loadouts and marks,** so a loaner another ship of the
  undo grants stays. One the member no longer holds takes its loadouts along (REQ-LOADOUT-019). The answer
  to the member's undo names them with the loaner's type, 100 at most and always the total; an
  administrator's undo sends the member the notice of REQ-LOADOUT-055 instead.
- If a client's ship change ends a loaner, undo cannot recover that loaner's loadouts or shares,
  including the member's own, even if the loaner returns. This loss is disclosed without another
  confirmation step. Both the member and administrator undo dialogs warn about the loss.
- **A loadout the client created stays when the member shared it or chose it for an unfinished mission.** It
  is skipped as `CHANGED_AFTERWARDS`, the page tells the member why, and the ship the client created for it
  stays as well. A share is the member's own when this client did not start it.
- A loadout or mark on a ship the client both created and deleted counts as set back.
- **A ship the client deleted returns with its loadouts as they were before the client's first write.** The
  ship's journal state keeps the id and counters of each loadout. If any id or counter is missing,
  the ship returns with all its loadouts and its active mark as they were at deletion. Earlier writes
  to them are skipped as `CHANGED_AFTERWARDS`. The ship has a new id,
  so a second undo that reaches further back does not find it and skips its earlier loadout writes as `GONE`.
- **A deleted loadout returns under a new id as well.** The member must select it again for each
  mission that used it. Undo never reattaches the choice, even when it restores the active mark.
  Both undo dialogs tell the user to select it again. A second undo that reaches further back does not
  recognise it: it skips the client's earlier writes to it as `CHANGED_AFTERWARDS`, and a mark that would go
  back to it is cleared as `ACTIVE_LOADOUT_GONE`, although a loadout of that name is there.
- **An undo counts as a change by someone else for the next one.** Setting a name, link or slots back
  raises the loadout's counter. A second undo that reaches back to the loadout's creation leaves it alone,
  and with it the ship the client created for it.
- **The active mark is the exception:** where an undo put it is nobody else's change. Undone run by run, the
  newest run first, the mark goes back as far as in one undo, whichever client's writes the undo before took
  back. **When an older run is undone first,** the mark a newer run of another client set stays. A loadout the
  older run deleted while it was active then returns inactive. It counts as restored, and the answer names it
  apart from the skipped entries, by the name it has again; an administrator's run keeps it as
  `ACTIVE_LOADOUT_CHANGED`. A loadout the client created itself is never the one named. The same holds when
  the member moved the mark since. The undo of the newer run puts the mark back to where that run found it,
  so after such a delete no loadout is active. A mark the
  member moved between two runs stays theirs when the runs are undone separately, and one the member moved
  between two undos always does; one undo over both runs sets the mark back to where it was before the first.
  One the member moved between two writes that an undo takes back goes with them, for a later undo as well.
  A mark that a retype cleared returns only with the ship's type, so not when a second undo leaves the ship as
  `CHANGED_AFTERWARDS`. The journal keeps with each undo how far it moved the mark's counter, on the newest
  entry of the ship that the undo closed, so that the note lasts as long as one of them.
- An undo is one transaction: when a part of it fails unexpectedly, nothing is taken back.
- Note writes are journaled as resource `LOADOUT_NOTE` with the note's counter and without its text, since
  the mass-change guard counts from the journal. The undo leaves them alone and neither counts nor lists
  them. The undo question says in general that notes are not set back, whether or not a client wrote one.
- **The guard counts deletes only** (REQ-XCH-021), of loadouts and of notes, each against its own number.
  Every stored loadout or note of the member that a delete names counts once, whatever counters the delete
  sends, since an earlier op of the set can make them right. The locks of REQ-LXCH-006 let two sets at once
  count one after the other.
- **Undoing a client's writes ends the shares it created** in that span, for the member's undo and the
  admin's, when it covers loadouts or everything. `exchange_share_origin` keeps which client and
  installation started a running share, and goes with it. The undo takes the member's sharing lock before
  the locks of the loaners and ships. Disconnecting a client ends none, but names their number.
- **An admin's undo never shows note entries:** not in its counts, the installation picker or the list of
  skipped entries (REQ-XCH-034).
- **Setting a ship back to its earlier type ends every share of the loadouts on it,** also one the member
  started, since a change of a ship's type does so wherever it comes from (REQ-LOADOUT-040). A loaner the
  undo takes away takes its loadouts and their shares along. Whether the member shared a loadout the client
  created is decided before that, so such a loadout still stays. The undo question says both (REQ-XCH-022),
  and the number of shares ended counts only the shares the client started.

**Acceptance**

- [x] A deleted loadout returns with entries and active mark, without notes and share.
  *`ExchangeLoadoutUndoTest`*
- [x] Replaced and renamed loadouts, swapped names and the marks return whatever order their ids have, on a
  full ship as well; a name the member took since stays. *`ExchangeLoadoutUndoTogetherTest`*
- [x] A deleted ship returns with its loadouts as they were before the client's first write; a journal row
  without their ids brings them back as they were when the ship went. *`ExchangeLoadoutUndoTogetherTest`*
- [x] The mark returns after the client retyped the ship, whether it moved the mark, deleted the marked
  loadout or did neither; one the member set since stays. *`ExchangeLoadoutUndoShipsTest`*
- [x] A ship or loadout the client created stays while it holds the member's loadout, change or note, and
  goes with the client's own. *`ExchangeLoadoutUndoShipsTest`*
- [x] The mark returns to the active loadout the client deleted, also when it then activated another one,
  retyped the ship or removed it. *`ExchangeLoadoutUndoShipsTest`*
- [x] A recreated loadout is active when it was at its delete and nobody moved the mark since, whatever it was at
  the client's first write. *`ExchangeLoadoutUndoShipsTest`*
- [x] The client's mark is cleared and named when the earlier active loadout does not return; the member's
  pages refresh, an administrator's undo is announced, and a second undo does not find the mark again.
  *`ExchangeLoadoutUndoShipsTest`, `ExchangeLoadoutUndoMarkTest`*
- [x] Undos in a row take the mark back run by run, also when the later run created or deleted the active
  loadout; one the member moved in between stays theirs. *`ExchangeLoadoutUndoMarkTest`*
- [x] When the older of two clients' runs is undone first, the loadout it deleted returns inactive and is
  named by its restored name, once and not as skipped; the undo of the newer run then leaves none active.
  *`ExchangeLoadoutUndoMarkTest`*
- [x] A deleted loadout is named as inactive also when the client later deleted one of its own that was
  active. *`ExchangeLoadoutUndoMarkTest`*
- [x] Random writes of a member and two clients, retypes, shares and change sets with several ops included, and
  random undos of the member and an administrator, in either order and also for ships alone, end as a model of
  these rules says: loadouts, marks, running shares and the number of shares ended.
  *`ExchangeLoadoutUndoRandomTest`*
- [x] Without a write of the member after the first run, a loadout the undo brings back and a second retype,
  the mark ends on the same loadout whether the runs are undone one by one or at once.
  *`ExchangeLoadoutUndoRandomTest`*
- [x] A created loadout stays while the member's own share of it runs or an unfinished mission uses it; one
  only the client shared goes. It stays as well when the undo sets the ship's type back, which ends that share.
  *`ExchangeLoadoutUndoSharesTest`*
- [x] An undo ends the shares the client started in the span and no other, apart from those a type set back or
  a loaner taken away ends, and a ban at the same moment ends each share once.
  *`ExchangeLoadoutUndoSharesTest`*
- [x] An undo waits for the lowest ship or loaner before it locks a higher one.
  *`ExchangeLoadoutUndoShipsTest`*
- [x] An undo locks the marks of its ships in ascending order of the ids, and its refinery orders before its
  stock rows and its ships. *`ExchangeLoadoutLockOrderTest`*
- [x] An undo of several loadouts, one that brings several ships with loadouts back, and one of a loadout
  beside personal or shared stock waits for a merge of two of their items and then restores them.
  *`ExchangeLoadoutItemRaceTest`*
- [x] An undo that waits for the Profit hierarchy or for the member's sharing lock holds no item meanwhile, and
  neither does an administrator's undo of stock alone. *`ExchangeLoadoutItemRaceTest`*
- [x] An undo whose item stays locked is refused in time with `409 PESSIMISTIC_LOCK`, takes nothing back and
  frees the Profit hierarchy; once the item is free, it succeeds. *`ExchangeLoadoutItemMergeTest`*
- [x] A merge beside an undo and a change set on one ship gives way, and both finish; so does a merge beside an
  undo that waits for a patch change. *`ExchangeLoadoutItemMergeTest`*
- [x] The loadouts of a loaner the undo ends are named to the member who undoes, and announced to the
  member when an administrator does; a loaner that is still granted keeps them. *`ExchangeUndoLoanersTest`*
- [x] A delete counts whatever counters it sends, and two sets at once do not pass the guard together.
  *`ExchangeLoadoutGuardTest`*
- [x] A client whose only writes were notes does not appear in the admin's preview or picker.
  *`ExchangeLoadoutNoteControllerTest`*
- [x] Deleting 26 loadouts in a day is held for confirmation; emptying their slots is not.
  *`ExchangeLoadoutWriteControllerTest`*

### Sharing

#### REQ-LXCH-009 — A client can create, end, open and take over a share

- **Creating** is idempotent, since a loadout has at most one code. Creating and ending are audited with the
  client. A sharing ban refuses creating.
- **A share that runs already stays the share of whoever started it.** The client's call answers with its
  code as a success, and an undo of the client leaves the share alone, except where REQ-LXCH-008 ends every
  share of a ship. A client can end it.
- **Opening** answers the kind of the code. A shared loadout comes with the content of REQ-LOADOUT-038
  for a client with `.read`, and as its kind only for one without. For a route only the kind comes; the
  client opens it through REQ-TXCH-014. With the route tool switched off (REQ-TXCH-001) the kind `ROUTE` still
  comes, while opening the route is refused.
- **Taking over** names the code, an own ship or loaner, and optionally a name, under the rules of
  REQ-LOADOUT-039.
- **A repeated take-over copies nothing twice.** The gateway relays the `Idempotency-Key`, and
  `exchange_loadout_take_over` keeps it with the copy, unique per member and client, as a bank raise and a
  job-order create keep theirs (REQ-BXCH-004, REQ-OXCH-004). A repeat answers the first copy as it is, renamed
  or not, also when the share ended; it costs no lookup and is not journaled. The key goes with the copy, so
  once that is deleted the same key copies again. The gateway caches no answer of a take-over, a refusal
  included, so a repeat within the hour tells the present state too, and one refused `VERSION_CONFLICT`
  because the owner saved the loadout meanwhile can succeed under the same key. The lookup runs under the
  member's loaner lock, so two repeats never both copy. It is the only create here that needs this: a `create` names its `externalId`, and a
  slot takes one note.
- **A take-over waits at most 1.5 s for its ship** and is otherwise `HANGAR_LOANERS_BUSY` (REQ-LXCH-006).
  For the parts and the paint it copies it waits as long, counted from its start, and is otherwise
  `PESSIMISTIC_LOCK` (REQ-LOADOUT-020).
- Opening and taking over each cost one lookup of the budget of REQ-TRADE-090.
- **A code travels in the body only** and stays out of paths, logs and the journal. An answer that carries
  one is not cached for replay.

**Acceptance**

- [x] Sharing twice gives the same code; a banned member's client gets `SHARING_BANNED`.
  *`ExchangeLoadoutShareControllerTest`*
- [x] A code opens with either scope, a loadout's content only with `.read`.
  *`ExchangeLoadoutShareControllerTest`, `ExchangeTradeRouteOpeningTest`, `ExchangeRoutesContractTest`*
- [x] An unknown and an ended code answer alike, and lookups by web and client count together.
  *`ExchangeLoadoutShareControllerTest`*
- [x] No stored idempotent answer holds a code. *`ExchangeLoadoutShareRouteTest`*
- [x] A take-over sent again under its key answers the first copy, renamed and with the share ended, also beside
  the first; another member, client or key gets a copy of its own, and so does the same key once the copy is
  deleted. *`ExchangeLoadoutTakeOverKeyTest`, `ExchangeLoadoutShareRouteTest`*
- [x] Through the gateway a repeat within the hour answers the new copy after an undo and the current name
  after a rename, and one refused beside the owner's save works under the same key.
  *`ExchangeLoadoutShareRouteTest`*
- [x] A take-over whose ship another write holds is refused in time and works later under the same key.
  *`ExchangeLoadoutTakeOverKeyTest`*

### Trade routes

#### REQ-LXCH-010 — A trade route shows a client no loadout it may not read

- **With `exchange.loadouts.read`** a route request names per hangar ship the active loadout (preset), the
  default one or a stored one (REQ-TXCH-012). A job, a saved route and a flight then tell per ship what
  the stored loadout means: which one counts, that the chosen one is gone, that the drive counts with
  its crafted values, and the slots where the factory part counts.
- **Without it** every hangar ship counts with its default loadout, and the result always says so, whether
  or not the ship has a loadout. Naming a stored one is `403 SCOPE_MISSING`.
- **A saved route, flight or job in which a stored loadout counts or was chosen,** by its choice today or
  in its snapshot, is `403 SCOPE_MISSING` for such a client, for renaming and deleting too. Nothing is
  written back. The list of saved routes shows it without figures. A choice that is gone answers like
  one that exists, so the client does not learn which of the two it is.
- **Accepted risk:** the `403` tells the client that a loadout counts there.

**Acceptance**

- [x] Without the scope, the results for a ship with and one without an active loadout are the same.
  *`ExchangeTradeRouteLoadoutsTest`.*
- [x] With it, a ship counts with the active, the default or a stored loadout, and the job names it;
  a loadout that is gone and another member's answer alike.
  *`ExchangeTradeRouteLoadoutsTest`.*
- [x] A flight with a stored loadout's drive is refused as a whole, never shown with fields removed.
  *`ExchangeTradeRouteHoldingsTest`.*
- [x] Without the scope, a job whose chosen loadout is gone answers like one whose loadout exists, for
  reading, stopping, a step, a save and a flight start; without `exchange.hangar.read` a job answers
  alike with and without a route.
  *`ExchangeTradeRouteLoadoutsTest`, `ExchangeTradeRouteHoldingsTest`.*

### Contract

#### REQ-LXCH-011 — The refusals of loadout writes

| Code | When |
| --- | --- |
| `UNMATCHED` | an unknown or foreign loadout, ship or loaner |
| `VERSION_CONFLICT` | a stale counter or note version, or a shared loadout its owner saved while it was taken over |
| `REMOVED_ELSEWHERE` | creating a loadout again that was deleted elsewhere, without `override` |
| `NAME_TAKEN` | the ship has a loadout of that name; names its id |
| `NAME_NOT_ALLOWED` | a name that is missing, over 60 characters, shows nothing, or holds a control character or one of U+202A to U+202E and U+2066 to U+2069 (REQ-LOADOUT-001) |
| `LOADOUT_LIMIT` | the ship holds ten loadouts |
| `LOADOUT_DORMANT` | any write but `link` and `delete` on a dormant loadout, or a ship that carries none |
| `SLOT_NOT_OFFERED` | a slot that takes no entry, the paint port, an ambiguous path and a path over 1000 characters included |
| `TOO_MANY_SLOTS` | the op would leave the loadout with more than 500 entries or more than 500 weapon assignments |
| `ITEM_DOES_NOT_FIT` | the fit rule refuses the item, the paint is not one of the ship type, or the item is unknown or no longer offered |
| `ACQUISITION_INVALID` | an acquisition on an empty entry, a quality without `crafted`, out of range, or on an unknown or repeated position |
| `BLUEPRINT_MISMATCH` | the blueprint does not produce the item, or one of several must be named |
| `ASSIGNMENT_NOT_ALLOWED` | an assignment on a slot that is no top mount, or on point defence |
| `LINK_NOT_ALLOWED` | a link outside `erkul.games` |
| `NOTE_TOO_LONG` | a note that is empty, over 2,000 characters, or with a control character other than a line break or tab |
| `SHARING_BANNED` | the member may not share |
| `SHARE_NOT_FOUND` | an unknown or ended code |
| `SHIP_TYPE_MISMATCH` | taking over onto a ship of another type |
| `SHARE_NOT_COPYABLE` | the shared loadout has a stale entry or paint |

The loadout module checks these limits (REQ-LOADOUT-025); the exchange only translates its refusals and
answers none of them with a `500`. The published documents state every limit.

**Acceptance**

- [x] Each code is registered in `docs/exchange/errors.md` and raised by its case.
- [x] Every refusal the loadout module can raise has its code here; a new one fails a test.
  *`ExchangeLoadoutReasonsTest`*

#### REQ-LXCH-012 — The contract grows additively, and a client is approved first

- JSON Schemas, the OpenAPI document, fixtures and goldens, the field ratchet, sandbox seed and realm,
  resource pages and one changelog entry come with the slice that builds a route (REQ-XCH-026,
  REQ-XCH-036).
- Name, Erkul link and note are member free text.
- No client gets a scope before its amendment in `docs/legal/approved-clients.md`. VerseKit's first one
  covers `exchange.loadouts.read`, `exchange.loadouts.write` and `exchange.catalog.loadouts.read`; notes
  and sharing need another one. Amendment and registry grant follow the release, each with a yes from the
  owner.

**Acceptance**

- [x] The contract test pins every schema, and `:frontend:checkExchangeDocs` passes with the new pages.
- [x] Crafted qualities in the write, loadout and feed examples retain their original recipe positions
  through the backend's conversion in both directions (REQ-P4K-027). *`ExchangeLoadoutQualityFixturesTest`*

#### REQ-LXCH-013 — The exchange's counters cover loadouts

The per-client counters of REQ-XCH-028 count feed and resolved reads, change sets and refusals by reason,
`SLOT_NOT_OFFERED` and `ITEM_DOES_NOT_FIT` among them, and the shares created per client. A client's write
announces in the rooms of REQ-LOADOUT-048 like a web write. Taking over a share or restoring a loadout
on undo refreshes the editor, hangar, unit overviews and the circles of open missions after commit.
Only the member's editor hears a private note change.

**Acceptance**

- [x] A refused slot counts once, under its reason and client. *`ExchangeChangeSetRunnerTest`*
- [x] An open editor of the member shows a client's change without a reload.
  *`ExchangeLoadoutWriteControllerTest`, `ExchangeLiveSyncTest`*
- [x] Undoing a rename and taking over a share reach each affected room once. Repeating the take-over
  under the same key sends nothing. A note reaches only the editor. *`ExchangeLoadoutLiveSyncTest`*

## Abuse cases

| Case | Answer |
| --- | --- |
| a client exposes loadouts the member wanted private | a scope and consent line of its own, audit with the client, undo ends the shares, sharing ban |
| a client deletes loadouts in bulk | guard and undo |
| a client empties loadouts | undo; the guard does not count it |
| guessing share codes | the lookup budget, shared with the web |
| reading loadouts through a trade route | default loadout or `403` |
| writing to another member's ship or loadout | answered like an unknown id |
| costly change sets | the limits of REQ-LXCH-006 |
