-- REQ-P4K-081, ADR-0419: the administrator's concept-ship override of a ship type and its own
-- optimistic counter, independent of the row version the catalogue syncs bump.
ALTER TABLE ship_type
    ADD COLUMN concept_override         VARCHAR(16) NOT NULL DEFAULT 'AUTOMATIC',
    ADD COLUMN concept_override_version BIGINT      NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_ship_type_concept_override
        CHECK (concept_override IN ('AUTOMATIC', 'CONCEPT_SHIP', 'FLIGHT_READY'));

COMMENT ON COLUMN ship_type.concept_override IS
    'The administrator''s concept-ship override (REQ-P4K-081): AUTOMATIC lets the sources decide, CONCEPT_SHIP and FLIGHT_READY force the mark.';
COMMENT ON COLUMN ship_type.concept_override_version IS
    'Optimistic counter of concept_override, bumped only by an override change.';

-- REQ-P4K-081: a P4K run reports every concept-ship override that contradicts the sources.
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_type;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_type
        CHECK (change_type IN ('ADDED', 'UNMATCHED', 'COVERED', 'MERGED', 'REVIEW',
                               'IDENTITY_MISMATCH', 'UNKNOWN_VALUE', 'CHANGED', 'VANISHED',
                               'REAPPEARED', 'SWEEP_SKIPPED', 'LOADOUT_ISSUES',
                               'CONCEPT_OVERRIDE_CONTRADICTED'));
