-- REQ-P4K-096..099: the scmdb correction set read for the LIVE channel and the scmdb
-- addresses a curator disabled.
CREATE TABLE p4k_scmdb_state (
    id                    UUID          PRIMARY KEY,
    version               BIGINT        NOT NULL DEFAULT 0,
    created_at            TIMESTAMPTZ   NOT NULL,
    updated_at            TIMESTAMPTZ   NOT NULL,
    channel               VARCHAR(16)   NOT NULL,
    set_version           VARCHAR(64),
    set_change_number     BIGINT,
    set_read_at           TIMESTAMPTZ,
    set_json              TEXT,
    blueprint_records     INTEGER       NOT NULL DEFAULT 0,
    blueprint_pools       INTEGER       NOT NULL DEFAULT 0,
    entities              INTEGER       NOT NULL DEFAULT 0,
    contracts             INTEGER       NOT NULL DEFAULT 0,
    build_change_number   BIGINT,
    last_attempt_at       TIMESTAMPTZ,
    last_outcome          VARCHAR(32),
    last_success_at       TIMESTAMPTZ,
    mismatch_since        TIMESTAMPTZ,
    CONSTRAINT uq_p4k_scmdb_state_channel UNIQUE (channel),
    CONSTRAINT chk_p4k_scmdb_state_channel CHECK (channel = 'LIVE'),
    CONSTRAINT chk_p4k_scmdb_state_outcome
        CHECK (last_outcome IS NULL
            OR last_outcome IN ('READ', 'UNCHANGED', 'NO_FILE_FOR_BUILD', 'FAILED')),
    CONSTRAINT chk_p4k_scmdb_state_set
        CHECK ((set_json IS NULL) = (set_change_number IS NULL))
);

-- One disable per address; the curator who disabled it is in the audit trail only.
CREATE TABLE p4k_scmdb_disable (
    id              UUID          PRIMARY KEY,
    version         BIGINT        NOT NULL DEFAULT 0,
    created_at      TIMESTAMPTZ   NOT NULL,
    updated_at      TIMESTAMPTZ   NOT NULL,
    kind            VARCHAR(32)   NOT NULL,
    record_guid     UUID          NOT NULL,
    field_path      VARCHAR(255)  NOT NULL,
    list_index      INTEGER,
    expected_value  TEXT          NOT NULL,
    reason          TEXT          NOT NULL,
    disabled_at     TIMESTAMPTZ   NOT NULL,
    CONSTRAINT chk_p4k_scmdb_disable_kind CHECK (kind IN ('ITEM', 'BLUEPRINT')),
    CONSTRAINT chk_p4k_scmdb_disable_list_index CHECK (list_index IS NULL OR list_index >= 0)
);

CREATE UNIQUE INDEX uq_p4k_scmdb_disable_address
    ON p4k_scmdb_disable (kind, record_guid, field_path, COALESCE(list_index, -1));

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
                          'CORRECTION_RAW_CHANGED', 'CORRECTION_TARGET_MISSING',
                          'SCMDB_ENTRY_UNMAPPED', 'SCMDB_CURATOR_DIFFERS',
                          'SCMDB_DISABLED_CHANGED'));
