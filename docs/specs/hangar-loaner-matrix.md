> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-30.
> **Owner area:** HANGAR · **Related ADRs:** [ADR-0419](../adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md)

# Loaner matrix — the catalogue side

## Context & goal

RSI sells ships that are not flight ready and lends their holders flight-ready ships instead. The
official statement of who gets which loaner is the RSI Knowledge Base article "Loaner Ship
Matrix" (article 360003093114). The Basetool reads that article and keeps every revision of it,
with every row as the article writes it, so that administrators can confirm what its texts mean
and the hangar can show members their loaners
([ADR-0419](../adr/0419-the-rsi-loaner-article-is-the-only-loaner-source.md)).

This spec is the catalogue side of the loaners: the source, the read, the revisions, the texts
with their confirmed mappings, applying a revision with the matrix's share of the concept mark and
the reads the hangar builds on, the administrators' per-pair overrides, the rollback to a kept
revision, and the page „Loaner-Matrix"; the member side is [`hangar-loaners.md`](hangar-loaners.md).

## Requirements

### REQ-HANGAR-021 — The article is read through the Help Center API from its own host only

`LoanerArticleClient` reads the article as JSON through the anonymous Zendesk Help Center API,
`GET https://support.robertsspaceindustries.com/api/v2/help_center/en-us/articles/{articleId}.json`.

- **Host and locale.** The scheme, the host and the `en-us` locale are fixed in the code; only the
  article id comes from configuration (`krt.loaner-matrix.article-id`, digits only, default
  `360003093114`). The client is built on the external `RestClient.Builder` (ADR-0204), which
  refuses non-external addresses and follows no redirect: any `3xx` answer other than `304` fails
  the read, so a redirect to another host is never followed.
- **Conditional.** Every read, scheduled or "read now", sends the `ETag` of the newest kept
  revision as `If-None-Match`; an unchanged article costs one `304` with an empty body. Before the
  first kept revision the read is unconditional.
- **Its own `User-Agent`.** `ProfitBasetool/<version> (+https://github.com/krt-profit/basetool)`,
  the version taken from the build information (`dev` in a build without it). No personal data.
- **A failed read.** A transport failure, a status other than `200` or `304`, a redirect, a
  response over 4 MiB or an envelope without `article.updated_at` fails the read: it changes
  nothing, records the attempt as `FAILED` (REQ-HANGAR-023) and counts once on
  `basetool_external_fetch_errors_total{source="rsi",reason="fetch"}` (REQ-OBS-011).

### REQ-HANGAR-022 — The body is parsed into plain-text rows, and a reshaped body changes nothing

`LoanerMatrixParser` reads the article's HTML body into plain text; the markup is never rendered,
kept for display or handed on. Character references are decoded, every run of whitespace (the
non-breaking space included) becomes one space and the ends are trimmed; the content of
`script`, `style`, `textarea`, `title` and `noscript` and every comment are skipped.

- **The table.** The body must hold exactly one table (a nested one counts), whose first row is the
  two headers "YOUR SHIP" and "OUR LOANER(S)" in any case. Every row below it must have exactly two
  cells and a non-empty ship cell.
- **A row as written.** The ship cell's text stays whole (grouped forms such as "Hull D, E" keep
  their comma). The loaner cell is split at commas and line breaks into its loaner texts, in their
  order; an empty item is no loaner, and a ship with an empty loaner cell keeps its row without
  loaners. A row is *marked* when one of its cells sets a text colour of its own (the article sets
  two loaner cells in red); a background colour is no mark. Nothing is filtered.
- **The stamp.** The first text block outside the table that starts with "Last Updated" is the
  revision's stamp, kept as plain text ("Last Updated: November 12th, 2026 |
  4.10.3-live.13165946"); a body without one has none.
- **Reshaped.** A body counts as reshaped, and the read changes nothing, when it is missing or
  empty, holds no table or more than one, has another header row, no row or more than 200 rows
  below the header, a row without exactly two cells or without a ship, a cell or a stamp over 200
  characters, or more than 1 MiB of UTF-8. The attempt is recorded as `PARTIAL` with a sync-report
  finding `LOANER_MATRIX_RESHAPED` naming the rule (`reason=…`), and the read counts on
  `basetool_external_fetch_errors_total{source="rsi",reason="reshaped"}`.

### REQ-HANGAR-023 — Every read is a recorded attempt, and every new content hash a kept revision

- **Attempts.** Every read is one attempt in `external_sync_run` through `SyncRunService`, source
  `RSI`, aggregate `LOANER_MATRIX` (REQ-DATA-035, REQ-DATA-038): `SUCCESS` when it kept a new
  revision, `UNCHANGED` for a `304` or a body with the newest revision's hash, `PARTIAL` for a
  reshaped body and `FAILED` for a failed read. Each finished attempt is audited as
  `CATALOGUE_SYNC_RUN_FINISHED` with `source=RSI` (REQ-AUDIT-001). `/admin/sync-reports` shows the
  attempts and the findings on a tab „RSI" beside UEX and SC Wiki.
- **Revisions.** A revision (`loaner_matrix_revision`) is a period in which the article's body had
  one content hash: the SHA-256 of the raw body. A read whose body hashes like the newest revision
  only confirms it — a new `updated_at` alone makes no revision; one with another hash keeps a new
  revision, even when the same content was kept before. A revision holds the raw body (at most
  1 MiB, never sent to a client, the frontend included), the article's `updated_at` when it was
  first read, the stamp, the `ETag` of the latest response that returned it, the content hash, the
  row count and when it was first read and last confirmed (by a `304` or the same hash). Its rows
  (`loaner_matrix_row`, `loaner_matrix_row_loaner`) hold the ship text, each loaner text with its
  position and the mark, in table order. Every revision is kept.
- **What a revision adds and drops.** A new revision writes one sync-report finding per row it adds
  (`LOANER_ROW_ADDED`) and per row of the revision before it that it drops (`LOANER_ROW_DROPPED`),
  each naming the ship text and `loaners=…;marked=…`, and one `SYNC_RUN_SUMMARY` with the row,
  added and dropped counts; a row whose texts or mark changed is one dropped and one added row. The
  first revision adds every row.
- **Keeping is not applying.** Keeping a revision grants no loaner and marks no ship type by
  itself; it is then applied, or waits, by REQ-HANGAR-031. Every read that keeps or confirms a
  revision also lists each concept-ship override that contradicts the matrix's result as a finding
  `CONCEPT_OVERRIDE_CONTRADICTED` (`external_name` the ship type, `override=…;sources=…`,
  REQ-P4K-081).

### REQ-HANGAR-024 — The read runs weekly from the last stored attempt, with a random spread

- **The instant.** The next read falls one interval (`krt.loaner-matrix.interval`, default `P7D`,
  at least one hour) after the start of the last read attempt in `external_sync_run`, whatever its
  status and whether it was scheduled or a "read now", shifted by up to the spread
  (`krt.loaner-matrix.spread`, default `PT12H`, shorter than half the interval) either way. The
  shift is drawn from a generator seeded with the attempt's id, so a restart computes the same
  instant and neither moves nor skips a read.
- **After downtime.** When that instant has passed, or no attempt was ever recorded, the read
  follows a random 5 to 60 minutes after the computation.
- **The trigger.** `AttemptTrigger` is a Spring `Trigger` that computes the instant each
  time the scheduler asks, which it does while a read still goes; when the last attempt cannot be
  read, the next firing follows within the hour. `AttemptJob` guards the firings: one reads only
  when the read is due — a "read now" since the
  trigger placed it moves the read a week past that — and only when no earlier firing still waits
  or reads. The scheduled read waits for the `SyncCoordinator` (`runExclusively`), rechecking that
  it is due once it holds the lock, and is recorded as the `ScheduledJob` `loaner_matrix_sync`
  (`TaskMetrics#recordCounting`). `krt.loaner-matrix.scheduler-enabled=false` switches the schedule
  off; "read now" works either way.

### REQ-HANGAR-025 — An administrator can read the article at once

`POST /api/v1/catalog/admin/loaner-matrix/read` (`ADMIN`) reads the article like the schedule,
conditionally with the stored `ETag`, and answers its outcome: `NEW_REVISION` (with the revision,
its stamp and row count), `UNCHANGED`, `RESHAPED` or `FAILED`. It runs only when no sync or import
holds the `SyncCoordinator` (`tryRunExclusively`) and is refused with `409` otherwise. It is
recorded under the `ScheduledJob` `loaner_matrix_sync` (`TaskMetrics#recordCountingRethrow`) and
audited as `CATALOGUE_LOANER_MATRIX_READ_REQUESTED` with its `outcome`; a refused request records
nothing. A "read now" counts as the last attempt of REQ-HANGAR-024.

### REQ-HANGAR-026 — The page „Loaner-Matrix" lists the reads and revisions

`/admin/loaner-matrix` is a page of the master-data navigation group, read and written by `ADMIN`
only, checked in the frontend (`@PreAuthorize`) and the backend
(`/api/v1/catalog/admin/loaner-matrix`, `@PreAuthorize`).

- **Head.** The eyebrow „Stammdaten", the title „Loaner-Matrix" and the action „Jetzt lesen", whose
  toast names the outcome: a new revision with its row count, unchanged since the last read, a
  reshaped article or a failed read with nothing taken over, or a running sync.
- **Tab „Revisionen"**, with the number of kept revisions: the last read with its time and
  outcome, the next scheduled read, the source with a link to the tab „RSI" of the sync reports,
  and the revision history newest first — stamp, first read and last confirmed, the article's
  update time, the row count and the state of REQ-HANGAR-033. It lists the newest 100 revisions
  and says how many more are kept. The raw body never reaches the page. The waiting revision's
  frame and the revision in force are REQ-HANGAR-033's.
- **Live update.** „Jetzt lesen" refreshes the tab shown in place, and every read, scheduled or a
  peer's, announces the sections `loaner-revisions`, `loaner-texts` and `loaner-pairs` in the
  global `CATALOGUE_ADMIN` room after it ends, so an open page follows it without a reload
  (REQ-FE-001…010).
- The tab „Texte" and the open texts of the tab „Revisionen" are REQ-HANGAR-029's; the tab „Paare"
  is REQ-HANGAR-040's, and „Diese Revision anwenden" on an earlier revision REQ-HANGAR-039's.

### REQ-HANGAR-027 — Every text of the matrix is resolved only by an administrator, and the mapping holds for every revision

A **text** is one distinct ship text or loaner text of the kept revisions, keyed by its kind (`SHIP`
for a ship cell, `LOANER` for an item of a loaner cell) and its wording as the article writes it
(`loaner_matrix_text`). Keeping a revision registers each text the matrix has not held before as
*open*; a known text keeps what an administrator decided, so a confirmed mapping holds for every
later revision with the same text and only new texts wait. A text counts as resolved only once an
administrator has confirmed its mapping or set it to ignore; nothing is taken unconfirmed.

- **Ship texts.** A ship text may map to any ship type, also to several (the text „Nautilus" to
  Nautilus and Nautilus Solstice Edition), hidden, retired and types the game files do not list
  included. A ship text whose type has no row yet is set to ignore and mapped once the row exists;
  the matrix never creates a ship type.
- **The loaner-target rule.** A loaner text maps only to flight-ready game types
  (`LoanerTargets`): a type that holds a P4K GUID, is not retired and is not a concept ship
  (REQ-P4K-081). Hiding a type does not matter. A write naming another type, or an unknown one, is
  refused with `400 CATALOGUE_LOANER_TEXT_MAPPING_REFUSED`.
- **Resting.** When a type a confirmed loaner text maps to later stops qualifying (it leaves the game
  files, retires or becomes a concept ship), the mapping stays but *rests*: the text shows the state
  „Ruht" with the types it waits for, and the type grants nothing until it qualifies again, when the
  text is confirmed once more without a write. The gauge
  `basetool_loaner_matrix_flags{kind="mapping_resting"}` counts the resting texts (REQ-OBS-011).
- **The writes.** An administrator confirms an open text, changes a confirmed text's types, sets a
  text to ignore (it then maps to no type and grants nothing) and maps an ignored text again; each
  takes effect at once (`PUT /api/v1/catalog/admin/loaner-matrix/texts/{id}/mapping`,
  `POST …/texts/{id}/ignore`, `ADMIN`). A text maps to at most 20 types. A write that changes nothing
  records nothing. Each act is its own audit event in the `CATALOGUE` area:
  `CATALOGUE_LOANER_TEXT_CONFIRMED`, `_REMAPPED`, `_IGNORED` and `_UNIGNORED`, subject the text
  labelled by its RSI text, details `kind`, `from` and `to` (REQ-AUDIT-001).
- **Concurrency.** Each text carries a `version` of its own; every write echoes it and a stale one is
  refused with `409`, so two administrators collide only on the same text (`OptimisticLock`).
- **Ship-type merges.** Mappings naming a ship type merged away move to the survivor
  (`LoanerTextShipTypeReferences`, REQ-DATA-042), and a mapped type counts as referenced, so the P4K
  import never retires it as unused (REQ-P4K-052).
- **The note.** The page explains a text's state with a note of the Basetool's own, never an
  administrator's free text: what a resting text waits for, what an ignored ship or loaner text
  means, and how a ship text without a type row is handled.

### REQ-HANGAR-028 — The matching proposes a type, and an administrator confirms the checked ones in one step

- **Proposals.** For an open text the RSI identities propose first: the one type holding an
  identity whose store name, with or without the manufacturer word, is the text (REQ-P4K-087,
  `RSI_IDENTITY`, „Vorschlag aus der RSI-Identität"); a store name several types hold proposes
  none. Failing that, the name matching of the hangar import (REQ-HANGAR-019,
  `ShipTypeMatcher#resolveImport`) proposes the canonical row of the one ship the text finds
  (`NAME_MATCH`, „Vorschlag aus dem Namensvergleich"). Both look at every ship type for a ship text
  and only at the flight-ready game types for a loaner text. A text that finds no ship or several
  has no proposal. The proposal names its source.
- **Flagged texts.** A grouped form — a text with a comma, "+", "&", "/", or the word "and" or
  "Variants" („Hull D, E", „Pulse (+ LX)", „Idris-M & P", „600i Explorer and Executive",
  „G12 Variants") — and an open text without a proposal are *flagged* (`GROUPED`, `NO_PROPOSAL`)
  and confirmed one at a time.
- **Confirmation by selection.** The administrator selects the open texts they checked and confirms
  them in one step (`POST /api/v1/catalog/admin/loaner-matrix/texts/confirm`, `ADMIN`), each with
  the types its picker holds and its own `version`, at most 500 at once. Nothing is preselected. It
  takes all or none: a text that is not open or is flagged is refused with
  `400 CATALOGUE_LOANER_TEXT_MAPPING_REFUSED`, a stale one with `409`, and nothing is confirmed. Each
  confirmed text records its own `CATALOGUE_LOANER_TEXT_CONFIRMED`.

### REQ-HANGAR-029 — The tab „Texte" and the open texts of the tab „Revisionen"

- **Tabs.** „Revisionen" (`/admin/loaner-matrix`, with the number of kept revisions) and „Texte"
  (`/admin/loaner-matrix/texts`, with the number of texts), `ADMIN` only, checked in the frontend
  and the backend (`GET /api/v1/catalog/admin/loaner-matrix/texts`).
- **Open texts on „Revisionen".** Above the reads, the newest revision's open texts in the
  article's order, each with a checkbox (none checked), the article text in quotes with its kind
  („Schiff (gewährt)" or „Loaner"), a type picker preset with the proposal and its source, and
  „Ignorieren". A flagged text carries a warning chip, no checkbox and its own „Bestätigen". The foot
  reads „n von m ausgewählt · nichts ist vorausgewählt" with „Ausgewählte bestätigen". The waiting
  revision's frame above them is REQ-HANGAR-033's.
- **Tab „Texte".** A search over the text and its mapped types, and the filter „Alle · Offen ·
  Bestätigt · Ignoriert · Ruht" with the count of each state, both in place without a request. Per
  text: the article text with its kind and the grouped-form mark, the mapped types (a resting type
  in red), the note of REQ-HANGAR-027 and the state label. „Zuordnung ändern" opens the type picker
  inline, preset with the mapped types or the proposal, with the hint „Wirkt sofort für alle
  Mitglieder" and „Speichern" / „Abbrechen"; „Ignorieren" sets a text that is not ignored to ignore.
- **The type picker.** The chosen types as removable chips and a search that adds one; it asks
  `GET /api/v1/catalog/admin/loaner-matrix/ship-types?kind=…&query=…` (`ADMIN`), which offers a ship
  text every ship type and a loaner text only the flight-ready game types, at most 50 by name.
- **Live update.** Every write answers with a toast naming the text and refreshes the tab shown in
  place, a stale `version` opens the conflict dialog, and each write announces `loaner-revisions`,
  `loaner-texts` and `loaner-pairs` in the `CATALOGUE_ADMIN` room after its commit, so a peer's open page follows
  it without a reload (REQ-FE-001…010). An open editor, the selection and the filter survive a
  refresh, and so do the chips a shown type picker holds unsaved, also through the refresh the
  administrator's own write starts; a failed write keeps its own editor and chips. Kept chips stay
  on the `version` they were made against, so saving them over a peer's change opens the conflict
  dialog. „Abbrechen" drops an editor's unsaved chips: reopened, with or without a refresh between,
  it shows the saved chips on the saved `version`.

### REQ-HANGAR-031 — A revision applies as a whole, automatically once every text is resolved

One kept revision is **in force**: the one the newest application names
(`loaner_matrix_application`: the revision, when, and how — `AUTOMATIC`, `PAST_THRESHOLD` or
`ROLLBACK`, REQ-HANGAR-039).
Applications are never changed or deleted, so the history knows every revision that was ever in
force. Before the first application no revision is in force and nothing is granted or marked.

- **All or nothing.** The newest kept revision is *pending* while it was never applied and no
  rollback set it aside (REQ-HANGAR-039). It
  applies only as a whole and only when every text of it is resolved (REQ-HANGAR-027); until then
  the revision in force stays and the pending one *waits for confirmations*. A failed, reshaped or
  unchanged read keeps no revision and applies none (REQ-HANGAR-022, REQ-HANGAR-023).
- **Automatically, as the system.** A pending revision whose last text is resolved applies at
  once, with no approval step: in the transaction of the read that kept it, of the mapping write
  that resolved its last text, or of the next read that finds the article unchanged. The actor is
  `system`, also when an administrator's write or "read now" started it, since no administrator
  decided its content (`AuthHelperService#runAsSystem`).
- **The half-rows threshold.** A pending revision that drops more than half of the rows of the
  revision in force (`2 × dropped > rows`, rows compared with their texts and mark as in
  REQ-HANGAR-023) does not apply automatically, even with every text resolved; it *waits for an
  administrator*. „Diese Revision anwenden" (`POST /api/v1/catalog/admin/loaner-matrix/revisions/{id}/apply`,
  `ADMIN`) applies it after a danger confirmation naming the revision and the rows it drops, the
  administrator as actor. The request names the revision; one that no longer waits past the
  threshold — a newer revision was read, a text of it is open, or it applied meanwhile — is refused
  with `409`. The first revision has no threshold.
- **Read through the current mappings.** The revision in force is always read through the
  current mappings of its texts (`LoanerMatrixResolver`): a mapping edit on a text of it takes
  effect at once, in the edit's transaction, under the administrator as actor.
- **What applying does.** It records the application, brings the matrix's share of the concept
  mark in line with the revision (REQ-HANGAR-032) and records
  `CATALOGUE_LOANER_REVISION_APPLIED`: subject the revision, labelled by its "Last Updated" stamp,
  details `mode`, `rows`, the `added` and `dropped` row counts against the revision before and the
  `previous` revision in force, then the loaner totals `members`, `loanersAdded` and
  `loanersRemoved` of the reconcile the apply runs (REQ-AUDIT-001, REQ-HANGAR-036); a mapping
  write's `CATALOGUE_LOANER_TEXT_*` event carries the totals of its own. It supersedes the waiting notice
  (REQ-HANGAR-033) and announces `loaner-revisions`, `loaner-texts` and `loaner-pairs` in the `CATALOGUE_ADMIN`
  room; a moved mark also announces the global catalogue room.
- **Serialised.** Keeping a revision, every mapping write, applying past the threshold, a rollback
  (REQ-HANGAR-039), every pair override (REQ-HANGAR-038) and the concept-ship override take the
  global loaner-grants advisory lock exclusively at their start
  (`ShipTypeRepository#lockLoanerGrants`), so no two of them judge the matrix on a stale read and
  two administrators confirming the last two texts at once apply the revision exactly once. The
  members' hangar writes take the same lock in shared mode, so they wait for a trigger and never
  reconcile against a matrix it is changing (REQ-HANGAR-036).
- **The members follow.** A revision applied, a mapping write and a pair override each end with
  the trigger handed to the `LoanerGrantsObserver`s once (`CatalogueTriggerEffects`), after the
  status observers: the hangar brings the loaners in line of every member who owns a ship of a
  concept type the trigger regranted (REQ-HANGAR-036), and the open matrix pages and the column
  „Loaner" of every open `/ship-data` page (`loaners` in the global catalogue room, REQ-ADMIN-001)
  refresh after the commit, as REQ-HANGAR-040 states. A mapping write whose last open text lets
  the pending revision apply is two triggers in one transaction, the mapping and the revision.

### REQ-HANGAR-032 — The applied revision marks concept ships and grants loaners

- **The matrix's share of the concept mark.** A ship type is *listed as granting* when a
  confirmed ship text of a row with at least one loaner text of the revision in force maps to it;
  the mark ignores how its loaner texts resolve. The listing is stored as
  `ship_type.loaner_matrix_grants`, written only by the matrix's triggers in their transaction
  (`LoanerMatrixMarks`), so no catalogue sync carries it back. A listed type that holds no P4K GUID
  is a concept ship unless its override says otherwise (`ConceptShips#sourcesMark`, REQ-P4K-081):
  the GUID guard keeps out a game ship the matrix lists, the Mustang Alpha rows, the included
  vessels and a ship that became flight ready while its row lingers. Every type whose concept mark
  moves with an applied revision or a mapping edit is handed to the status observers in one call
  and recorded as `CATALOGUE_SHIP_TYPE_CONCEPT_MARK_CHANGED` with `cause=MATRIX`, under the
  trigger's actor. `/ship-data` names the listing in the administrator's sources line („Matrix:
  gewährt Loaner").
- **`LoanerGrants`** (`catalogue.api`): which loaner types a set of ship types grants under the
  revision in force through the current mappings, as pairs of a ship type and a loaner type. It
  reads the effective pairs of REQ-HANGAR-038: the revision's pairs without those set to *Do not
  grant*, plus those set to *Grant*. Only a concept ship grants and only a flight-ready game type
  is granted (`LoanerTargets`): a text set to ignore grants nothing, and neither does a resting
  mapping, a resting pair or a row of a flight-ready ship. Hidden types grant and are granted. The
  reconciler and `items` of the Exchange matrix route (REQ-XCH-059) read it.
- **The possible loaner types** (`catalogue.api.PossibleLoanerTypes`): every resolved pair of the
  revision in force, CCU Game's reading of the matrix, optionally restricted to given ship types.
  Rows of flight-ready ships are in it and hidden types too; the grant rule, resting mappings and
  the overrides do not apply. The Fleetview import (REQ-HANGAR-015) and `possibleLoaners` of the
  Exchange matrix route (REQ-XCH-059) read this one function. Both reads are empty before the first
  applied revision.

### REQ-HANGAR-033 — A waiting revision shows its frame and banner and tells the administrators

A pending revision *waits* for confirmations while a text of it is open, and for an administrator
while it is past the half-rows threshold (REQ-HANGAR-031).

- **Its frame** on the tab „Revisionen", first, in a warning frame: „Wartende Revision" with its
  stamp, read time and row count; the diff box „Neu" / „Entfällt" with the rows it adds and the
  rows of the revision in force it drops, as the article writes them, and the line „Wirkung", the
  dry run of applying it now (REQ-HANGAR-037). Beside each row the box names the pair overrides
  (REQ-HANGAR-038) whose entry check the revision in force meets and the waiting one would fail,
  each with its setting and its pair in the words of the tab „Paare": beside an added row each
  *Grant* whose pair the row names and the revision in force does not („Artikel deckt danach ab ·
  Eintrag kann weg"), beside a dropped row each *Do not grant* whose pair the row names and the
  waiting revision can no longer name, one an open text of it may still name excepted („Greift
  danach nicht mehr · Eintrag kann weg"); the backend computes both under the current mappings and
  overrides on every read, and every pair override, mapping and applied revision announces
  `loaner-revisions` (REQ-HANGAR-040), so the box follows a pair override in place. Then the hint that it applies automatically once every text
  is resolved, or that it waits for a release past the threshold, and which revision holds until
  then; past the threshold, „Diese Revision anwenden". Then the
  open texts (REQ-HANGAR-029) and the revision in force: „Angewendete Revision" with its stamp,
  when and how it was applied („automatisch" or „von einem Admin über die Schwelle freigegeben"),
  its rows and its last confirming read. The revision history marks the waiting revision
  „Wartet", the one in force „Angewendet" and every one in force before „Früher angewendet", with
  its last application, and offers „Diese Revision anwenden" on every revision REQ-HANGAR-039 may
  put in force again.
- **The banner** „Loaner-Matrix wartet", for administrators only, naming the revision and the
  open confirmations or the threshold, and the revision that holds until then: below the tabs of
  both tabs of the page „Loaner-Matrix" and below the page head of `/ship-data`, there with the
  link „Zur Loaner-Matrix" (`GET /api/v1/catalog/admin/loaner-matrix/waiting`, `ADMIN`, `204` while
  none waits). Every read, mapping write and apply announces `loaner-revisions` in the
  `CATALOGUE_ADMIN` room, on which both pages re-render it in place.
- **The notice** `LOANER_MATRIX_REVISION_WAITING` goes to the role `ADMIN` (a `ROLE` selector,
  seeded rule `62200000-0000-0000-0000-000000000068`, `V471`, actor excluded) when a revision
  starts waiting: a read keeps a revision that waits, or the last confirmation leaves it waiting
  past the threshold. It names the stamp `revision`, the number `open` of open texts and the coded
  `reasonCode` (`OPEN_TEXTS`, `ROW_THRESHOLD`), links to `/admin/loaner-matrix` and can be muted.
  Every notice carries the fixed entity of the matrix, so a newer waiting notice supersedes the one
  before and `LOANER_MATRIX_REVISION_APPLIED`, which creates no notification, clears it when a
  revision applies.
- **Monitoring** (REQ-OBS-011): `basetool_loaner_matrix_revision_waiting_age_seconds{reason}` is
  how long the waiting revision has waited since its first read, on the series of its reason
  (`open_texts`, `row_threshold`) and 0 on the other, and `basetool_loaner_matrix_open_texts`
  counts its open texts; both read 0 while none waits. The alert `LoanerMatrixRevisionWaiting`
  (`warning`) fires once a revision has waited 7 days; the panels 19 and 20 of the row „Loaner" on
  `12-p4k-catalogue` show both gauges.

### REQ-HANGAR-038 — An administrator overrides the article per pair, keyed on ship types

Each pair "granting type → loaner type" carries one of three settings
(`loaner_pair_override`, `LoanerPairOverrides`):

- *Automatic* (`AUTOMATIC`): the article decides;
- *Grant* (`GRANT`): an entry of the administrator's own;
- *Do not grant* (`DO_NOT_GRANT`): an article pair switched off.

The setting is keyed on the two ship types, not on article text, so it survives a rewording and
holds across revisions and rollbacks. A pair never set has no row and counts as *Automatic*; once
set, the row stays, also when it is set back to *Automatic*, so its counter keeps counting.

- **Effective pairs.** The effective pairs are the pairs the revision in force names through the
  current mappings (REQ-HANGAR-032), without those set to *Do not grant*, plus those set to
  *Grant*; `LoanerGrants` reads them, and the dry runs of REQ-HANGAR-037 and REQ-HANGAR-039 apply
  the same overrides to their candidate. The grant rule stays: only a concept ship grants and only
  a flight-ready game type is granted, so a pair that stops meeting either *rests* and grants
  nothing until it meets both again. The possible loaner types of REQ-HANGAR-032 apply no override.
- **Entry checks.** *Grant* needs a concept ship as the granting type and a flight-ready game type
  as the loaner type (`LoanerTargets`). *Grant* on a pair the revision in force names already is
  refused, and so is *Do not grant* on a pair it does not name; both answer
  `400 CATALOGUE_LOANER_PAIR_OVERRIDE_REFUSED`, as does an unknown type or a pair naming one type
  twice. Setting *Automatic* is always allowed. A write that repeats the pair's setting changes and
  records nothing.
- **Flags.** When a later revision names a pair set to *Grant*, or no longer names a pair set to
  *Do not grant*, the override stays and the tab „Paare" flags it: „Artikel deckt ab · Eintrag
  kann weg" (`COVERED_BY_ARTICLE`) and „Greift nicht mehr · Eintrag kann weg"
  (`NO_LONGER_APPLIES`). A pair set to *Do not grant* that the waiting revision no longer names is
  flagged „Greift nach der wartenden Revision nicht mehr" (`NO_LONGER_APPLIES_AFTER_WAITING`)
  before it applies. An effective pair that rests is flagged „Ruht · Typ nicht flugbereit"
  (`LOANER_NOT_FLIGHT_READY`) or „Ruht · kein Konzeptschiff" (`GRANTING_NOT_CONCEPT_SHIP`). The
  system deletes no administrator's override; only the administrator clears one.
- **A catalogue trigger.** Setting or clearing an override takes effect at once, under the
  administrator as actor: `PUT /api/v1/catalog/admin/loaner-matrix/pairs` (`ADMIN`) takes the
  loaner-grants lock exclusively (REQ-HANGAR-031) and ends with the trigger `PAIR_OVERRIDE` handed
  to the `LoanerGrantsObserver`s, so the reconciler brings the loaners of the owners of the
  granting type in line when the pair's grant changed, and a removed assigned loaner sends the gap
  notice (REQ-HANGAR-036). It moves no concept mark.
- **Concurrency.** Each pair override carries a `version` of its own; a write echoes the counter
  the page showed, `null` for a pair never set, and a stale one is refused with `409`, so two
  administrators collide only on the same pair.
- **Audit** (REQ-AUDIT-001). Setting *Grant* or *Do not grant* records
  `CATALOGUE_LOANER_PAIR_OVERRIDE_SET`, setting *Automatic* `CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED`,
  both in the `CATALOGUE` area without a target user; subject the pair's override row, labelled
  like „Kraken → Polaris" from the two type names; details `shipType`, `loanerType`, `from`, `to`
  and the loaner totals `members`, `loanersAdded`, `loanersRemoved` of the reconcile.
- **Ship-type merges** (REQ-DATA-042). Overrides naming a ship type merged away move to the
  survivor (`LoanerPairOverrideShipTypeReferences`); where both carry a setting other than
  *Automatic* for one pair, the survivor's stays, and a pair that would name the survivor twice
  goes. An override counts as a reference, so the P4K import never retires its types as unused
  (REQ-P4K-052).
- **Monitoring** (REQ-OBS-011). `basetool_loaner_matrix_flags` counts the resting pairs of the tab
  (`kind="pair_resting"`), the overrides the article covers (`override_covered`) and the
  switched-off pairs the applied or the waiting revision no longer names
  (`override_no_longer_applies`); a pair override's reconcile counts on
  `basetool_loaner_changes_total{trigger="pair_override"}`, which `LoanerMassRemoval` watches.

### REQ-HANGAR-039 — An administrator can put an earlier kept revision in force again

- **Which revision.** Any kept revision other than the one in force and the pending one
  (REQ-HANGAR-031), whose texts are all resolved: one in force before, or one that never applied
  and no longer waits, a revision an earlier rollback set aside included. The pending revision has
  its own release.
- **The dry run.** „Diese Revision anwenden" in the revision history opens a danger confirmation
  naming the revision and the dry run of REQ-HANGAR-037 against it under the current mappings and
  pair overrides: the members touched, the loaners added and removed and how many of the removed a
  mission unit carries, computed when the confirmation opens
  (`GET /api/v1/catalog/admin/loaner-matrix/revisions/{id}/impact`, `ADMIN`). The confirm stays
  disabled until the figures arrive. Nothing is stored or written.
- **The rollback.** `POST /api/v1/catalog/admin/loaner-matrix/revisions/{id}/rollback` (`ADMIN`)
  records an application with the mode `ROLLBACK`, the administrator as actor, and then does what
  applying does (REQ-HANGAR-031): it moves the matrix's concept marks, reconciles the members and
  records `CATALOGUE_LOANER_REVISION_APPLIED` with `mode=ROLLBACK`, the row counts against the
  revision in force, the `previous` revision and the loaner totals. A revision in force, the pending
  one or one with an open text is refused with `409`, an unknown one with `404`. The answer and the
  toast name the effect.
- **It holds until the article changes.** The revision stays in force until a newer revision
  applies; the next new revision is read, waits and applies automatically as usual, measured
  against the revision now in force. The revision that was pending at the rollback is *set aside*
  (`loaner_matrix_revision.set_aside_at`): it no longer waits and never applies automatically, so
  a read that finds the article unchanged keeps the rollback in force; the rollback's applied notice
  supersedes its waiting notice, and an administrator can put it in force like any earlier kept
  revision once its texts are resolved.
- **No master switch.** Loaners start with the first applied revision and stay; nothing turns them
  all off. A single type's loaners stop through the concept-ship override *Flight ready*
  (REQ-P4K-081), by ignoring its text (REQ-HANGAR-027) or with *Do not grant* (REQ-HANGAR-038).

### REQ-HANGAR-040 — The tab „Paare" shows every granting type with its pairs

- **The tab.** „Paare" (`/admin/loaner-matrix/pairs`, with the number of granting types), `ADMIN`
  only, checked in the frontend and the backend (`GET /api/v1/catalog/admin/loaner-matrix/pairs`).
  It carries the banner „Loaner-Matrix wartet" below its tabs like the other two.
- **Granting types.** Every concept ship and every type an override set to *Grant* or *Do not
  grant* names as granting, by name, each with its type chip, „n Loaner wirksam" (its pairs that
  grant now) and „Hinweis" while a pair of it is flagged. Selecting one shows its pairs beside the
  list; the selection survives a refresh.
- **Pairs.** The pairs the revision in force names for the type and its overridden ones, by the
  loaner's name: the loaner with its type chip and the flags of REQ-HANGAR-038, the source
  („Artikel", „Eigener Eintrag", „Abgeschaltet") and the setting „Automatisch · Gewähren · Nicht
  gewähren", which writes at once. „Gewähren" on a pair the article names is refused with a
  message before a request.
- **Loaner gewähren.** Below the pairs, a picker of flight-ready game types (the search of
  REQ-HANGAR-029 for a loaner text) with „Loaner gewähren", which sets the chosen pair to *Grant*.
- **Live update.** Every write answers with a toast naming its effect — the members touched, the
  loaners added and removed and the mission units told of a gap — and refreshes the tabs in place;
  a refused or stale write re-renders the tab so it shows what holds. A catalogue trigger
  (REQ-HANGAR-036) that can have changed what the tabs show announces `loaner-revisions`,
  `loaner-texts` and `loaner-pairs` in the `CATALOGUE_ADMIN` room after its commit, and `loaners`
  in the global catalogue room for the column „Loaner" of `/ship-data` (REQ-ADMIN-001), so a peer's
  open page follows without a reload (REQ-FE-001…010): a revision applied or rolled back, a mapping
  write, a pair override and a ship-type merge always, since they write the pairs, settings or
  types the pages name; a concept-ship override and a P4K write only when the catalogue's side of
  the pages differs from the trigger's start (`CatalogueTriggerEffects`, `LoanerGrantsLock`,
  ADR-0421 amendment 3). That side is what concept ships grant and every ship type as the pages
  show it beside its concept mark (`LoanerCatalogueSnapshot`): its name, whether it holds a P4K
  GUID, which its chip shows, and whether it is retired, which with the GUID decides whether a
  pair naming it rests. A P4K import's settlement compares with the snapshot read right before the
  import; one that cannot tell, the daily repair run's or one finding an earlier import's marks
  pending, announces.

## Abuse cases

- **A spoofed source.** The host, the scheme and the locale are fixed; the article id is digits
  only; no redirect is followed; the external client refuses non-external addresses.
- **Hostile content.** The body is parsed into plain text and never rendered; a body over 1 MiB,
  more than 200 rows or a cell over 200 characters is refused as reshaped; the response is capped
  at 4 MiB. Texts reach the admin page and the audit label only as escaped plain text.
- **Overusing "read now".** It is admin-only, reads conditionally, and the coordinator refuses it
  while a sync runs; each one is audited and moves the next scheduled read a week on.
- **A read that drops much.** Keeping a revision changes nothing a member sees; a revision applies
  only as a whole with every text resolved by an administrator, and one that drops more than half
  of the rows in force waits for an administrator's confirmed release.
- **A revision that grants widely.** It marks only types without a P4K GUID that a confirmed ship
  text names, and only a concept ship grants; every moved mark is audited with its counts.
- **Two administrators at once.** The loaner-grants lock serialises every trigger, so the last two
  confirmations apply a revision once, and a release names its revision and is refused once it no
  longer waits.
- **Flooding administrators.** One waiting notice per revision and reason, each superseding the
  one before; an applied revision clears it.
- **A mapping taken unchecked.** No text is resolved without an administrator, nothing is
  preselected, and a grouped form or a text without a proposal cannot ride along in a confirmation
  by selection, in the page or in a crafted request.
- **A loaner that is no game ship.** The loaner-target rule is checked on every write, and a type
  that stops qualifying rests instead of granting.
- **A stale form.** Each text's own `version` refuses an edit made against an older state with
  `409`.
- **Hostile text in the audit trail.** The audit label is the article's plain text, capped at 200
  characters; no administrator's free text is stored or recorded.
- **A wide own entry or a mass removal.** Only `ADMIN` sets a pair override or rolls back; *Grant*
  needs a concept ship and a flight-ready loaner, each write is audited with its counts, every
  assigned loaner that leaves sends the gap notice, and catalogue-driven removals above 20 an hour
  raise `LoanerMassRemoval`.
- **A stale override form.** Each pair's own `version` refuses a setting made against an older
  state with `409`; a pair cleared and set again keeps counting, so an old form never matches.
- **A rollback taken blind.** The confirmation shows the dry run and stays disabled until it
  arrives; a revision with an open text, the one in force and the pending one cannot be rolled back
  to.

## Acceptance criteria

- [x] The client asks the RSI host over HTTPS with its own `User-Agent`, conditionally with the
  stored `ETag`, refuses a redirect and counts a failed read once (`LoanerArticleClientTest`).
- [x] The parser reads a body of the recorded shape into its rows, stamp and marks, and refuses two
  tables, a nested table, a wrong header, a row of another shape and each limit
  (`LoanerMatrixParserTest`). The fixture reproduces the recorded body's shape with a selection of
  rows, not the article itself.
- [x] Each read is a recorded attempt with the right status; a new hash keeps a revision with its
  rows and reports its adds and drops; a `304` or the same hash only confirms the newest revision;
  a reshaped or failed read changes nothing (`LoanerMatrixReaderIntegrationTest`).
- [x] The next read falls 7 days ± 12 hours after the last attempt, the same after a restart, and
  5 to 60 minutes after the start once it has passed (`LoanerMatrixScheduleTest`,
  `LoanerMatrixPropertiesTest`).
- [x] A firing reads only when due and waits for a running sync; "read now" is refused while one
  runs and is audited (`LoanerMatrixSchedulerTest`, `AttemptJobTest`, `LoanerMatrixReadNowTest`).
- [x] The page and the read are admin-only; the revisions reach the page without their raw bodies
  (`AdminLoanerMatrixControllerTest`, `AdminLoanerMatrixPageControllerMvcTest`).
- [x] `LoanerMatrixReadStale` fires after 8 days without a complete read and stays silent while the
  read is switched off (`monitoring/prometheus/tests/loaner_matrix_read_stale_test.yml`).
- [x] A kept revision registers each distinct text once as open, and a confirmed mapping holds for a
  later revision while only its new texts wait (`LoanerMatrixReaderIntegrationTest`).
- [x] A ship text maps to any types; a loaner text only to flight-ready game types, hidden or not; a
  mapped loaner type that stops qualifying rests and the mapping stays; each act records its event;
  a stale `version` is refused on the same text only; the selected texts are confirmed in one step,
  a grouped one or one without a proposal is refused there; a merge moves the mappings
  (`LoanerTextMappingsIntegrationTest`, `LoanerTextFormsTest`).
- [x] The text routes are admin-only, a stale `version` answers `409` and a refused mapping `400`
  (`AdminLoanerMatrixTextControllerTest`); the tabs render the open texts with nothing preselected
  and the texts with their states, and the writes are relayed (`AdminLoanerMatrixTextsPageControllerMvcTest`).
- [x] Saving or ignoring a text keeps every other open editor and open text with the chips its
  picker holds unsaved, a failed save keeps its own, a cancelled editor shows the saved chips again,
  and kept chips are saved with the `version` they were made against
  (`frontend/scripts/loaner-texts.test.mjs`).
- [x] `basetool_loaner_matrix_flags{kind="mapping_resting"}` counts the resting texts
  (`LoanerMatrixFlagGaugesTest`).
- [x] A revision waits while a text is open and applies as the system with its last text, the
  revision before it holding until then; one within the threshold applies when read; one past it
  waits for an administrator, whose release applies it, and a release of a revision that does not
  wait answers `409`; a mapping edit of the revision in force takes effect at once under the
  administrator; each apply records `CATALOGUE_LOANER_REVISION_APPLIED` and the moved marks
  `cause=MATRIX` (`LoanerMatrixApplyIntegrationTest`).
- [x] A reshaped or failed read leaves the revision in force (`LoanerMatrixReaderIntegrationTest`).
- [x] The matrix marks a type without a GUID it lists as granting, never one with a GUID, and an
  override overrules it (`ConceptShipsTest`, `LoanerMatrixApplyIntegrationTest`).
- [x] `LoanerGrants` grants only a concept ship's flight-ready loaners, nothing for an ignored text,
  a resting mapping or a game ship's row; the possible loaner types are every resolved pair,
  optionally restricted (`LoanerMatrixApplyIntegrationTest`).
- [x] One revision marking two types of a member tells that member once
  (`LoanerMatrixApplyIntegrationTest`).
- [x] A read lists the concept-ship overrides that contradict the matrix
  (`LoanerMatrixApplyIntegrationTest`).
- [x] The waiting revision's notice goes out once per revision and reason, and an apply supersedes
  it; the waiting and apply routes are admin-only (`LoanerMatrixApplyIntegrationTest`,
  `AdminLoanerMatrixControllerTest`, `SeededNotificationRulesIntegrationTest`).
- [x] The tab „Revisionen" shows the banner below the tabs, the waiting frame with its diff and
  release, the revision in force and the history states; the tab „Texte" and `/ship-data` show
  the banner to administrators only, `/ship-data` with its link; the release is relayed
  (`AdminLoanerMatrixPageControllerMvcTest`, `ShipDataPageControllerMvcTest`).
- [x] The waiting revision's diff names beside an added row the *Grant* overrides it covers and
  beside a dropped row the *Do not grant* overrides it takes with it, and nothing for a revision
  that affects none or a switched-off pair an open text may still name
  (`LoanerPairOverridesIntegrationTest`); the box renders them with their setting, pair and effect
  in German and English (`AdminLoanerMatrixPageControllerMvcTest`).
- [x] The gauges read the waiting revision's age on its reason's series and its open texts
  (`LoanerMatrixWaitingGaugesTest`); `LoanerMatrixRevisionWaiting` fires after 7 days of waiting
  for either reason and stays silent below (`monitoring/prometheus/tests/loaner_matrix_revision_waiting_test.yml`).
- [x] The effective pairs are the article's without *Do not grant* plus *Grant*, and the members'
  loaners follow at once; each entry check refuses its write and a repeated setting records
  nothing; a stale counter answers `409` on the same pair only; a later revision flags the
  overrides, which stay; a pair whose loaner stops qualifying rests; the tab lists every concept
  ship and every type an override names; a merge moves the overrides with the survivor's winning;
  each write records its event; the export's „granted by" follows the effective pairs
  (`LoanerPairOverridesIntegrationTest`).
- [x] A rollback puts an earlier revision in force with the counts its dry run showed and records
  `mode=ROLLBACK`; the revision in force, the pending one and one with an open text are refused;
  a revision that waited past the threshold is set aside, so a read that finds the article
  unchanged does not apply it; the next new revision applies as usual
  (`LoanerMatrixRollbackIntegrationTest`).
- [x] `basetool_loaner_matrix_flags` counts the resting pairs and the flagged overrides
  (`LoanerMatrixFlagGaugesTest`); `LoanerMassRemoval` counts pair-override removals
  (`monitoring/prometheus/tests/loaner_mass_removal_test.yml`).
- [x] The pair and rollback routes are admin-only and answer `400` and `409` (`AdminLoanerMatrixControllerTest`);
  the tab „Paare" renders the granting types, the pairs with their sources, settings and flags and
  the grant picker, the history offers „Diese Revision anwenden" only where it applies, and the
  writes are relayed (`AdminLoanerMatrixPairsPageControllerMvcTest`).
- [x] A pair override refreshes the matrix pages and the column „Loaner" whatever the grants did; a
  P4K import's settlement refreshes them when a grant or a ship type's name, P4K GUID or retirement
  changed since the snapshot read before the import, and not when none did
  (`CatalogueTriggerEffectsTest`, `LoanerGrantsLockTest`, `P4kLoanerSettlementIntegrationTest`).
