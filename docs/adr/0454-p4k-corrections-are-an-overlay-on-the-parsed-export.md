# ADR-0454 — P4K corrections are an overlay on the parsed export

- **Status:** Accepted. Amendment 1 (2026-12-23): in a list the import cannot read, a correction
  changes one identified entry or nothing.
- **Date:** 2026-12-14
- **Deciders:** Repository owner (@greluc), by merging the change that brings it
- **Related:** [ADR-0336](0336-a-complete-p4k-kind-sweeps-vanished-rows-behind-a-mass-guard-and-every-run-keeps-a-change-report.md)
  (change report and review cases) · [ADR-0446](0446-the-p4k-import-reads-the-reduced-basetool-catalogue-of-p4kx-0-5.md)
  (the reduced catalogue) · [ADR-0453](0453-catalogue-upkeep-is-a-permission-the-catalogue-curator-role-carries.md)
  (`CATALOGUE_CORRECT`) · spec [`p4k-catalogue.md`](../specs/p4k-catalogue.md) (`REQ-P4K-091`…`095`)
  · issues #3092, #3077, #3079, #3106

## Context

The game files are sometimes wrong: a manufacturer code, a cargo figure, an item a shop lists that
it does not sell. The P4K import leads every value the archive holds (REQ-P4K-001), so a hand edit
of the catalogue row is overwritten by the next APPLY, and the leading source cannot be switched
off per value without losing the next real change CIG makes. The organisation also wants scmdb's
community corrections, which name a value in the export, not a Basetool row (#3108). Both need a
way to say "this value of the export is wrong, use that one" that survives every run, says why,
and notices when CIG fixes the file or the value moves under it.

## Decision

1. **A correction addresses a value of the export, not a row.** Its address is the record's kind
   and GUID, a field path through the parsed record (`tiers[0].craftTimeSeconds`,
   `optional[slot=second].count`) and, for a list, an entry index. It stores the corrected value
   as the canonical JSON of the field's type, the raw value it stands against, its source
   (`CURATOR` or `SCMDB`), a curator's one-line reason in German and English (scmdb's note as the
   English reason only) and an optional evidence link.
   One correction per address and source is live; a lifted one stays as history, and a reason it
   replaced stays in its reason history.
2. **An overlay applies the live corrections to the parsed catalogue before any reconciler**
   (`P4kCorrectionOverlay`). The reconcilers read the corrected records and do not know about
   corrections, so a correction wins on every import, preview included, and changes nothing a
   reconciler decides. A curator's correction wins over an scmdb one on the same address. A list
   entry can be replaced or removed, never inserted. A correction sits on the record it names
   only: what other records derive from it follows through the reconcilers.
3. **A run reports and settles what each correction did.** A replaced value is a `CORRECTED` row of
   the change report with both values, without them for a game text. A run opens a review case
   when the export now carries the corrected value (`CORRECTION_SOURCE_FIXED`, the correction then
   changes nothing), when the raw value differs from the one the correction stands against
   (`CORRECTION_RAW_CHANGED`, the correction still applies) or when the path reaches nothing
   (`CORRECTION_TARGET_MISSING`). A correction whose record the export does not list rests: no
   case, no change. Correction cases settle like the item cases: an open one the run no longer
   raises closes as resolved, a resolved one it raises again reopens.
4. **A curator resolves a correction's case as keep or lift.** Keep leaves the correction live and,
   for a changed raw value, takes the raw value the run saw as the one the correction stands
   against. Lift ends the correction, so the next APPLY imports the raw value again. No other case
   is lifted, and a correction's case is never hidden or assigned.
5. **Curators write through the API under `CATALOGUE_CORRECT`, scmdb corrections only through the
   sync.** Create, change and lift take the `SyncCoordinator` lock without waiting and echo the
   version. Every write and every case decision is an audit event whose details carry the address,
   the source, the changed fields and the reason lengths, never the reason or the link. The
   curators' ids outlive their accounts like every catalogue act and lose the name after three
   years (REQ-DATA-047).

## Consequences

- A wrong value is fixed once and stays fixed across every run, with its reason beside it, without
  turning the P4K lead off for the field.
- When CIG fixes a value or moves it, a review case asks whether the correction is still wanted;
  nothing is lifted in silence.
- A correction can only change values the parsed model holds. A value the reduced catalogue does
  not carry needs the catalogue to carry it first (ADR-0446).
- The corrected value is JSON a curator writes. This slice has no editing UI; the API validates the
  path and the value against the record's type.

## Amendment 1 (2026-12-23) — in a list the import cannot read, a correction changes one entry or nothing

**Context.** The import keeps the stored fire modes, default mounts and declared ports of an item
whose rows it cannot read completely (REQ-P4K-003). The reconcilers then read no corrected list, so a
correction needs a way to the stored one. Its address names an entry by its position in the export,
and a dropped row, an unreadable role or a repeated key makes that position point at a neighbour.

**Decision.** A list of an item is written as a whole or stays as a whole. In one that stays, a
correction changes a value of the one stored entry whose key the export and the store each hold
exactly once, never the key, the whole entry or the list. Anything less certain changes nothing and
opens `CORRECTION_TARGET_MISSING`. The same case opens when a stat needs another value the export
cannot give beside the corrected one, and when the table of a list would refuse it with the
correction. The corrections of a record are judged together: those that cannot be stored are left
out until the rest can, whatever order they were made in. A value no list could hold is refused when
the correction is made, by the same constraints the run checks. In a list the import reads, a
correction still goes by its position, because the whole list is written from the export.

**Rejected.** Matching by position or by the first entry with the key: it changes a neighbour without
anyone noticing. Holding back every list with a repeated key: three weapons of the LIVE export state
one, and their lists would never be written.

**Consequences.** A correction can rest while the export cannot be read, and the review case says so.
`P4kRecordLists` describes an item's lists to the overlay: which stay, what is stored and what their
tables refuse. So the overlay still changes records only.
