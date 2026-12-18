-- REQ-P4K-014: a kind's UNMATCHED rows stay only under the latest run that read the kind completely;
-- an APPLY drops those of every other run itself, and this removes the ones earlier APPLYs kept.
DELETE FROM p4k_import_change change
USING p4k_import_run run
WHERE change.change_type = 'UNMATCHED'
  AND run.id = change.run_id
  AND EXISTS (SELECT 1
              FROM p4k_import_run later
              JOIN p4k_import_run_kind later_kind ON later_kind.run_id = later.id
              WHERE later.applied_at > run.applied_at
                AND later_kind.kind = change.kind
                AND later_kind.completeness = 'COMPLETE');
