# ADR-0336 — A complete P4K kind sweeps vanished rows behind a mass guard and every run keeps a change report

- **Status:** Accepted (implemented for the five base kinds; the category, starmap and shop tables
  join the sweep with their areas). Amendment 1 (2026-12-18): a later complete run replaces a
  kind's `UNMATCHED` report rows. Amendment 2 (2026-12-23): the mass guard covers the tables of item
  values. Amendment 3 (2026-12-23): a held run does not raise the number the guard measures against.
  Amendment 4 (2026-12-23): the guard covers the loadout trees and link rows too.
- **Date:** 2026-11-05
- **Deciders:** @greluc
- **Related:** the P4K catalogue spec (REQ-P4K-011…016), [`docs/specs/p4k-catalogue.md`](../specs/p4k-catalogue.md) ·
  `REQ-DATA-014`, `REQ-DATA-015` ([`data-persistence.md`](../specs/data-persistence.md)) ·
  issue #2888 · map #2884 ·
  [p4kx catalogue contract](https://github.com/p4kx-org/p4kx/blob/main/docs/basetool-catalog.md) ·
  [ADR-0335](0335-the-p4k-import-reads-catalogue-version-2-behind-a-synchronous-live-only-gate-and-records-every-run.md) ·
  [ADR-0346](0346-catalogue-admin-activity-is-audited-in-its-own-domain.md)

## Context

A game patch removes items, ships and other records. The UEX and SC Wiki syncs stamp vanished rows
through a page-walk census (REQ-DATA-014), which does not fit a file import. The P4K catalogue is a
file: `completeness.<kind>` says per kind whether it holds every record (`complete`) or a filtered
selection (`partial`). A wrong or truncated file must not hide a large part of the catalogue, and
an admin needs to see what a patch changed, what the catalogue holds that the Basetool lacks, and
which rows need a human decision.

## Decision

1. **Sweep per kind, on a valid census only.** The sweep runs per kind (items, ships,
   manufacturers, materials, blueprints, and the commodity and blueprint categories of ADR-0339
   and ADR-0340) when the kind's `completeness` is `complete`, the run
   carries at least one record of that kind, and no GUID occurs twice within the kind. A duplicate
   voids the census: the import logs a WARN and skips the sweep for that kind. A `partial` kind is
   neither stamped nor cleared, and the report records "sweep skipped: partial".
2. **Only P4K-known rows are stamped.** The sweep sets `p4k_deleted_at` only on rows with a
   `p4k_uuid` that this run did not match. Rows the P4K never knew are never stamped.
3. **Mass guard.** The preview shows per kind how many rows the sweep would stamp. Above 5 % of the
   kind's P4K-known rows, APPLY stamps that kind only when the admin ticks a separate "apply marking
   anyway" box; otherwise the import runs and only that kind's sweep is skipped and reported. The
   threshold is a code constant.
4. **Reappearance.** A later match sets `p4k_deleted_at` back to NULL and the report lists the
   record as `REAPPEARED`.
5. **Visibility.** A P4K-stamped row drops out of every picker and search used to create a new
   reference. Existing references (inventory, hangar, job orders, missions) stay and show a "no
   longer in the game" notice. Nothing is deleted. The P4K stamp wins over UEX and the Wiki; the
   report flags a row still live there ("VANISHED, still live in UEX/Wiki"), and the other sources'
   markers stay independent. UEX stays leading for prices and terminals.
6. **Change report.** A new table `p4k_import_change` references `p4k_import_run` and is never
   pruned. Each row holds the kind, GUID, change type, field name, old value and new value. The
   change types are `ADDED`, `VANISHED` and `REAPPEARED` (by GUID); `CHANGED` with old and new
   value, only for fields the import writes, the old value read from the row before it is overwritten;
   `UNMATCHED`, one row per catalogue record with no Basetool row, holding GUID, `className`,
   `name.en` and `recordPath`; and `REVIEW`. `external_sync_report` keeps receiving only the run
   summary.
7. **Display.** `/admin/p4k-import` lists the applied runs (Build, time, admin, counts per kind);
   a run opens its report, filterable by kind and change type, paginated and live via `krtFetch`.
   The sync-reports page gets a P4K tab. A PREVIEW computes the same report and shows it on the job
   without writing `p4k_import_run` or `p4k_import_change`; it expires with the job after 7 days.
8. **Lasting review status.** Previously seeded rows a current seeding rule would not create, and
   records with unclear playability, carry a review status on the row (open / reviewed). Each run
   sets newly found cases to open and logs them as `REVIEW`; `/admin/p4k-import` lists the open
   cases. An admin resolves a case as "keep" or "hide". "Hide" works like the P4K stamp, and a later
   match never lifts it. The row records who resolved the case and when.

## Consequences

- A truncated, filtered or duplicated catalogue cannot hide rows; a large sweep needs an explicit
  admin tick.
- Rows vanished from the game stay referenced by member data, and members see that they left the
  game.
- `p4k_import_change` grows with every APPLY and is never pruned, apart from the `UNMATCHED` rows
  of Amendment 1; no catalogue snapshot is kept.
- The sweep gets its own requirement in the P4K catalogue spec, `docs/specs/p4k-catalogue.md`, and
  REQ-DATA-014 points to it. The review resolutions are audited (ADR-0346); the stamped count,
  skipped sweeps and open review cases are monitored (REQ-OBS-022).

## Alternatives considered

- **Sweep a `partial` kind too.** Rejected: a filtered selection is no census, and every record the
  filter left out would be stamped.
- **A review copy per run.** Rejected for a lasting status on the row, so a decided case stays
  decided and an open one is listed once.

## Amendment 1 (2026-12-18) — a later complete run replaces a kind's unmatched list

**Context.** `PostgresDatabaseOutgrowsSharedBuffers` fired on 2026-12-17 with the application
database at 336 MB against 384 MB `shared_buffers` (REQ-DATA-016). `p4k_import_change` held 47 MB of
it, 117 845 rows in four runs. Every run had stored its `UNMATCHED` list again — 12 241, 13 053,
13 059 and 13 040 rows, nearly the same records each time — so about 4 MB of each APPLY's report
repeated the run before it. An `UNMATCHED` row describes the catalogue's state, the records without
a Basetool row, not a change the run made.

**Decision.** An APPLY drops, in its own transaction, the `UNMATCHED` rows that every other run
wrote for the kinds it read completely; a partial kind replaces nothing. A kind's unmatched list is
therefore the one of the latest run that read it completely. The run's counts in
`p4k_import_run_kind` stay, every other change type stays for good, and `CATALOGUE_P4K_APPLIED`
records the number of rows dropped. `V517` applies the rule to the runs before it. Decided by
@greluc on 2026-12-18.

**Consequences.** The report grows by a run's changes only, about 1 MB per APPLY instead of 5 MB.
An older run's report no longer lists its unmatched records, while its counts still show how many
there were.

## Amendment 2 (2026-12-23) — the mass guard covers the tables of item values

**Context.** A complete catalogue that no longer states an item's stat, fact, fire mode, default
mount or port removes the stored row. A dataset that p4kx reads only in part without saying so would
empty such a table, and nothing in the preview or the report would show it.

**Decision.** Each table of item values is guarded like a kind, with its own share: removing more
than 5 % of its rows needs the box "apply marking anyway", the result lists the table with its rows
and the rows to remove, and a table whose rows were kept is a `SWEEP_SKIPPED` row, in a preview as
in an APPLY (REQ-P4K-012). The vehicle armour facts are a table of their own, because they come from
a dataset with its own completeness. In a list of an item, a weapon's fire modes included, the rows
the guard holds back stay beside the written ones; they are counted per key, because the catalogue may
repeat one. What a correction removes is an admin's decision already: it is neither counted nor held.

**Consequences.** A change in the game that removes many values at once needs the box once. The rows
a guard keeps lose their attestation (ADR-0448 Amendment 7).

## Amendment 3 (2026-12-23) — a held run does not raise the number the guard measures against

**Context.** The share was taken of the rows stored after the reconcilers. Of 100 rows a catalogue drops
6 and adds 30: the preview, which adds nothing, counted 6 of 100 and showed the kind as held, while the
APPLY counted 6 of 130, less than 5 %, and swept it. Counting before the run writes is not enough: a
held run still adds its rows, so the second APPLY of the same catalogue would pass the guard.

**Decision.** A kind's live rows are counted before the run writes. While a hold stands, the guard
measures against the smaller of the stored rows and the number the last held APPLY measured against,
per kind and per table (REQ-P4K-012). One rule ends a hold: the admin released it with the box, or
the run judged every stored row and its removal was within the guard. A run that keeps a row for
another reason than the guard, because its owner is not listed or its list or value cannot be read,
has not judged it, so the hold and its number stand. The reconcilers count those rows. `P4kSweeper`
decides for a kind and `P4kTableSweep` for a table. The box releases the kinds and tables the
applied preview named, read from that preview's stored result, never the guard as a whole. Two
conditions limit it. It releases nothing once a run was applied after the preview was computed: the
numbers the admin confirmed are then no longer those the run would remove, even under the same name.
And it lets a named kind or table go only while the removal is not larger than the preview showed,
because merges, corrections and assigned review cases change the stored rows without a run.
`P4kImportService` records the released holds the run did not judge. Each run reports the holds it
leaves, and the dialog lists them. So the number is read from the `SWEEP_SKIPPED` rows of the newest
applied run, which are kept; it needs no column of its own. The page names the number and why it is
smaller than the stored rows.

**Rejected.** Comparing only the numbers of the preview with those of the APPLY: equal counts may
stand for other rows, and the admin would still have to be told what changed. Counting the rows a
held run added and subtracting them: the rows carry no run, and the result would differ from the
number the admin saw. A column on the run: the report already holds it. A list of the outcomes that
leave a hold: each new reason to keep a row would need an entry, and one without it deletes held
rows without the box.

**Consequences.** The guard gets stricter only while a hold stands. An admin who neither ticks the box
nor uploads a catalogue that removes less keeps being asked.

## Amendment 4 (2026-12-23) — the mass guard covers the loadout trees and the link rows

**Context.** The loadout trees of ships and items, the ships of a paint, the items of a shop and the
ship variants are written by the import alone, like the tables of Amendment 2, and a run removed any
number of them unseen.

**Decision.** Each of them is guarded and reported like a table of item values, under the kind it
belongs to. A loadout counts as one tree, however many ports it has. A tree the run keeps
unconfirmed loses the origins of its ports and its digest: the digest covers the origins, so
without it the next APPLY that lists the loadout writes the tree and its origins again. What
Amendment 3 says of items that are not complete holds for the owner of each table: the paints, the
shops and the ships.

Rows that outlive a stamped owner — item values, fire modes and the item rows of a shop — do not count,
neither for the share nor as rows a run must judge. The guard of the owners' kind decided on
that removal, and no later run could judge the rows, so they would keep a hold standing for good.

**Consequences.** An export that covers only some loadouts (selection `shipAndVehicleRoots`) hides
the item trees from the public exchange until one that covers all of them is applied.
