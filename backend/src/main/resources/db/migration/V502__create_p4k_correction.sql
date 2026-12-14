-- REQ-P4K-091..095: corrections of single P4K export values, applied on every APPLY until lifted.
CREATE TABLE p4k_correction (
    id                   UUID          PRIMARY KEY,
    version              BIGINT        NOT NULL DEFAULT 0,
    created_at           TIMESTAMPTZ   NOT NULL,
    updated_at           TIMESTAMPTZ   NOT NULL,
    kind                 VARCHAR(32)   NOT NULL,
    record_guid          UUID          NOT NULL,
    field_path           VARCHAR(255)  NOT NULL,
    list_index           INTEGER,
    source               VARCHAR(16)   NOT NULL,
    corrected_value      TEXT          NOT NULL,
    raw_value            TEXT,
    last_seen_raw_value  TEXT,
    reason_de            TEXT,
    reason_en            TEXT,
    evidence_url         VARCHAR(2048),
    created_by           UUID,
    made_against_run_id  UUID          REFERENCES p4k_import_run (id) ON DELETE SET NULL,
    last_applied_run_id  UUID          REFERENCES p4k_import_run (id) ON DELETE SET NULL,
    lifted_at            TIMESTAMPTZ,
    lifted_by            UUID,
    CONSTRAINT chk_p4k_correction_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT',
                        'STARMAP_OBJECT', 'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'REPUTATION_PERK_LIST', 'FACTION_REPUTATION', 'GAME_FACTION')),
    CONSTRAINT chk_p4k_correction_source CHECK (source IN ('CURATOR', 'SCMDB')),
    CONSTRAINT chk_p4k_correction_list_index CHECK (list_index IS NULL OR list_index >= 0),
    CONSTRAINT chk_p4k_correction_curator
        CHECK (source <> 'CURATOR'
            OR (created_by IS NOT NULL AND reason_de IS NOT NULL AND reason_en IS NOT NULL)),
    CONSTRAINT chk_p4k_correction_lifted CHECK (lifted_by IS NULL OR lifted_at IS NOT NULL)
);

-- One live correction per address and source; a lifted one stays as history.
CREATE UNIQUE INDEX uq_p4k_correction_live
    ON p4k_correction (kind, record_guid, field_path, COALESCE(list_index, -1), source)
    WHERE lifted_at IS NULL;

CREATE INDEX idx_p4k_correction_lifted_at ON p4k_correction (lifted_at);
CREATE INDEX idx_p4k_correction_made_against_run ON p4k_correction (made_against_run_id)
    WHERE made_against_run_id IS NOT NULL;
CREATE INDEX idx_p4k_correction_last_applied_run ON p4k_correction (last_applied_run_id)
    WHERE last_applied_run_id IS NOT NULL;

CREATE TABLE p4k_correction_reason_history (
    correction_id  UUID           NOT NULL REFERENCES p4k_correction (id) ON DELETE CASCADE,
    position       INTEGER        NOT NULL,
    reason_de      TEXT,
    reason_en      TEXT,
    evidence_url   VARCHAR(2048),
    replaced_at    TIMESTAMPTZ    NOT NULL,
    replaced_by    UUID           NOT NULL,
    PRIMARY KEY (correction_id, position)
);

-- A review case about a correction names it.
ALTER TABLE p4k_review_case
    ADD COLUMN correction_id UUID REFERENCES p4k_correction (id) ON DELETE SET NULL;
CREATE INDEX idx_p4k_review_case_correction ON p4k_review_case (correction_id)
    WHERE correction_id IS NOT NULL;

ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_reason;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_reason
        CHECK (reason IN ('UNCLEAR_PLAYABILITY', 'SEEDED_NOT_CREATABLE', 'GUID_CONFLICT',
                          'NAME_CONFLICT', 'PRODUCT_KEY_UNRESOLVED', 'PRODUCT_KEY_AMBIGUOUS',
                          'STARMAP_LINK_AMBIGUOUS', 'STARMAP_LINK_NOT_FOUND',
                          'SHOP_LINK_AMBIGUOUS', 'SHOP_LINK_NOT_FOUND', 'RESOURCE_JOIN_NONE',
                          'RESOURCE_JOIN_SEVERAL', 'NO_RESOURCE_GROUP', 'PLEDGE_AMBIGUOUS',
                          'PLEDGE_NOT_CREATABLE', 'PLEDGE_PLAYABLE_SHIP', 'PLEDGE_RETIRED_ROW',
                          'STORAGE_REGISTRATION_GONE', 'CORRECTION_SOURCE_FIXED',
                          'CORRECTION_RAW_CHANGED', 'CORRECTION_TARGET_MISSING'));

ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_resolution;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_resolution
        CHECK (resolution IN ('KEEP', 'HIDE', 'ASSIGN', 'RESOLVED', 'APPLIED', 'LIFT'));

ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_resolved;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_resolved
        CHECK ((status = 'OPEN' AND resolution IS NULL AND resolved_by IS NULL AND resolved_at IS NULL)
            OR (status = 'REVIEWED' AND resolution IN ('KEEP', 'HIDE', 'ASSIGN', 'APPLIED', 'LIFT')
                AND resolved_by IS NOT NULL AND resolved_at IS NOT NULL)
            OR (status = 'REVIEWED' AND resolution = 'RESOLVED' AND resolved_by IS NULL
                AND resolved_at IS NOT NULL));

ALTER TABLE p4k_import_change DROP CONSTRAINT IF EXISTS chk_p4k_import_change_type;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_type
        CHECK (change_type IN ('ADDED', 'UNMATCHED', 'COVERED', 'MERGED', 'REVIEW',
                               'IDENTITY_MISMATCH', 'UNKNOWN_VALUE', 'CHANGED', 'VANISHED',
                               'REAPPEARED', 'SWEEP_SKIPPED', 'LOADOUT_ISSUES',
                               'CONCEPT_OVERRIDE_CONTRADICTED', 'CORRECTED'));

-- A correction row names its field path and list index.
ALTER TABLE p4k_import_change ALTER COLUMN field_name TYPE VARCHAR(300);
