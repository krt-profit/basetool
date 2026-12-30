ALTER TABLE p4k_correction
    ADD COLUMN replacement_pending BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN placement_path TEXT;

UPDATE p4k_correction AS correction
SET replacement_pending = TRUE
FROM p4k_import_run AS applied
WHERE correction.last_applied_run_id = applied.id
  AND correction.source = 'CURATOR'
  AND correction.lifted_at IS NULL
  AND EXISTS (
      SELECT 1
      FROM audit_event AS event
      WHERE event.domain = 'CATALOGUE'
        AND event.event_type = 'CATALOGUE_CORRECTION_CHANGED'
        AND event.subject_id = correction.id
        AND event.occurred_at > applied.applied_at
        AND event.details LIKE '%changed=correctedValue%'
  );
