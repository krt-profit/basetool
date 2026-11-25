> **Doc type:** Living spec — kept in sync with `main`. Last reviewed: 2026-11-25.
> **Owner area:** HANGAR · **Related ADRs:** [ADR-0411](../adr/0411-the-rsi-loaner-article-is-the-only-loaner-source.md)

# Loaner matrix — the catalogue side

## Context & goal

RSI sells ships that are not flight ready and lends their holders flight-ready ships instead. The
official statement of who gets which loaner is the RSI Knowledge Base article "Loaner Ship
Matrix" (article 360003093114). The Basetool reads that article and keeps every revision of it,
with every row as the article writes it, so that administrators can confirm what its texts mean
and the hangar can show members their loaners
([ADR-0411](../adr/0411-the-rsi-loaner-article-is-the-only-loaner-source.md)).

This spec is the catalogue side of the loaners: the source, the read, the revisions and the page
„Loaner-Matrix". The texts and their mappings, applying a revision, the pair overrides and the
rollback join it with their slices; the member side gets a spec of its own.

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
- **Nothing applies yet.** Keeping a revision grants no loaner and marks no ship type; applying a
  revision follows with its own requirement.

### REQ-HANGAR-024 — The read runs weekly from the last stored attempt, with a random spread

- **The instant.** The next read falls one interval (`krt.loaner-matrix.interval`, default `P7D`,
  at least one hour) after the start of the last read attempt in `external_sync_run`, whatever its
  status and whether it was scheduled or a "read now", shifted by up to the spread
  (`krt.loaner-matrix.spread`, default `PT12H`, shorter than half the interval) either way. The
  shift is drawn from a generator seeded with the attempt's id, so a restart computes the same
  instant and neither moves nor skips a read.
- **After downtime.** When that instant has passed, or no attempt was ever recorded, the read
  follows a random 5 to 60 minutes after the computation.
- **The trigger.** `LoanerMatrixReadTrigger` is a Spring `Trigger` that computes the instant each
  time the scheduler asks. A firing reads only when the read is due — a "read now" since the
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
- **Tab „Revisionen"**, read-only, with the number of kept revisions: the last read with its time
  and outcome, the next scheduled read, the source with a link to the tab „RSI" of the sync
  reports, and the revision history newest first — stamp, first read and last confirmed, the
  article's update time and the row count. It lists the newest 100 revisions and says how many
  more are kept. The raw body never reaches the page.
- **Live update.** „Jetzt lesen" refreshes the tab in place, and every read, scheduled or a peer's,
  announces the section `loaner-revisions` in the global `CATALOGUE_ADMIN` room after it ends, so
  an open page follows it without a reload (REQ-FE-001…010).
- The tabs „Texte" and „Paare" join with their slices.

## Abuse cases

- **A spoofed source.** The host, the scheme and the locale are fixed; the article id is digits
  only; no redirect is followed; the external client refuses non-external addresses.
- **Hostile content.** The body is parsed into plain text and never rendered; a body over 1 MiB,
  more than 200 rows or a cell over 200 characters is refused as reshaped; the response is capped
  at 4 MiB. Texts reach the admin page and the audit label only as escaped plain text.
- **Overusing "read now".** It is admin-only, reads conditionally, and the coordinator refuses it
  while a sync runs; each one is audited and moves the next scheduled read a week on.
- **A read that drops much.** Keeping a revision changes nothing a member sees; applying one is
  bounded by its own rules.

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
  runs and is audited (`LoanerMatrixSchedulerTest`, `LoanerMatrixReadNowTest`).
- [x] The page and the read are admin-only; the revisions reach the page without their raw bodies
  (`AdminLoanerMatrixControllerTest`, `AdminLoanerMatrixPageControllerMvcTest`).
- [x] `LoanerMatrixReadStale` fires after 8 days without a complete read and stays silent while the
  read is switched off (`monitoring/prometheus/tests/loaner_matrix_read_stale_test.yml`).
