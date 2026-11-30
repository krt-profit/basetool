-- REQ-P4K-081: a P4K run reports every concept-ship override that contradicts the sources.
ALTER TABLE p4k_import_change DROP CONSTRAINT IF EXISTS chk_p4k_import_change_type;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_type
        CHECK (change_type IN ('ADDED', 'UNMATCHED', 'COVERED', 'MERGED', 'REVIEW',
                               'IDENTITY_MISMATCH', 'UNKNOWN_VALUE', 'CHANGED', 'VANISHED',
                               'REAPPEARED', 'SWEEP_SKIPPED', 'LOADOUT_ISSUES',
                               'CONCEPT_OVERRIDE_CONTRADICTED'));
