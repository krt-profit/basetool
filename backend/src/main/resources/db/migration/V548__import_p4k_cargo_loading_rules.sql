-- REQ-P4K-120: the game's global records of the cargo loading times (seconds) and fees (aUEC), keyed
-- by their GUID; written by the P4K import only. NULL is a value the record does not state. The
-- values per box size are arrays of {boxScu, value} by ascending size.

CREATE TABLE cargo_loading_rule (
    id                     UUID                     PRIMARY KEY,
    p4k_uuid               UUID                     NOT NULL,
    class_name             VARCHAR(255)             NOT NULL,
    base_loading_seconds   DOUBLE PRECISION,
    base_unloading_seconds DOUBLE PRECISION,
    deck_seconds_per_scu   DOUBLE PRECISION,
    box_loading_seconds    JSONB,
    box_unloading_seconds  JSONB,
    base_fee               DOUBLE PRECISION,
    box_fees               JSONB,
    p4k_value_origins      JSONB                    NOT NULL DEFAULT '{}'::jsonb,
    p4k_synced_at          TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id        UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at         TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at          TIMESTAMP WITH TIME ZONE,
    version                BIGINT                   NOT NULL DEFAULT 0,
    created_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at             TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_cargo_loading_rule_p4k_uuid UNIQUE (p4k_uuid),
    CONSTRAINT ck_cargo_loading_rule_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object')
);

CREATE INDEX idx_cargo_loading_rule_p4k_seen_run ON cargo_loading_rule (p4k_seen_run_id);

-- The kind joins the run, the change report, the review case and the correction.
ALTER TABLE p4k_import_run_kind DROP CONSTRAINT chk_p4k_import_run_kind_kind;
ALTER TABLE p4k_import_run_kind
    ADD CONSTRAINT chk_p4k_import_run_kind_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE',
                        'CARGO_LOADING_RULE'));
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_kind;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE',
                        'CARGO_LOADING_RULE'));
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_kind;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE',
                        'CARGO_LOADING_RULE'));
ALTER TABLE p4k_correction DROP CONSTRAINT chk_p4k_correction_kind;
ALTER TABLE p4k_correction
    ADD CONSTRAINT chk_p4k_correction_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT',
                        'STARMAP_OBJECT', 'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'REPUTATION_PERK_LIST', 'FACTION_REPUTATION', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE',
                        'CARGO_LOADING_RULE'));
