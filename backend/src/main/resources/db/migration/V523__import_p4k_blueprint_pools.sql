-- REQ-P4K-106: the blueprint pools of the P4K catalogue, keyed by their GUID, with their slots and
-- the contracts that draw from them. A slot names its blueprint by GUID without a foreign key, so
-- a blueprint the Basetool lacks keeps its slot; title and title_de are game texts (REQ-P4K-033).

CREATE TABLE blueprint_pool (
    id                UUID                     PRIMARY KEY,
    p4k_uuid          UUID                     NOT NULL,
    class_name        VARCHAR(255)             NOT NULL,
    total_weight      DOUBLE PRECISION,
    p4k_value_origins JSONB                    NOT NULL DEFAULT '{}'::jsonb,
    p4k_synced_at     TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id   UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at    TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at     TIMESTAMP WITH TIME ZONE,
    version           BIGINT                   NOT NULL DEFAULT 0,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_blueprint_pool_p4k_uuid UNIQUE (p4k_uuid),
    CONSTRAINT ck_blueprint_pool_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object')
);

CREATE INDEX idx_blueprint_pool_p4k_seen_run ON blueprint_pool (p4k_seen_run_id);

-- One blueprint a contract reward may draw, in the catalogue's order; duplicates are kept.
CREATE TABLE blueprint_pool_slot (
    pool_id          UUID             NOT NULL REFERENCES blueprint_pool (id) ON DELETE CASCADE,
    position         INTEGER          NOT NULL,
    blueprint_guid   UUID,
    weight           DOUBLE PRECISION,
    p4k_value_origin VARCHAR(16),
    PRIMARY KEY (pool_id, position),
    CONSTRAINT chk_blueprint_pool_slot_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

CREATE INDEX idx_blueprint_pool_slot_blueprint_guid ON blueprint_pool_slot (blueprint_guid);

-- One contract that draws from a pool, named by its generator record and its contract id.
CREATE TABLE blueprint_pool_reward_source (
    pool_id               UUID             NOT NULL REFERENCES blueprint_pool (id) ON DELETE CASCADE,
    position              INTEGER          NOT NULL,
    generator_guid        UUID,
    generator_record_path TEXT,
    contract_id           UUID,
    title                 TEXT,
    title_de              TEXT,
    chance                DOUBLE PRECISION,
    p4k_value_origin      VARCHAR(16),
    PRIMARY KEY (pool_id, position),
    CONSTRAINT chk_blueprint_pool_reward_source_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- The kind joins the run, the change report, the review case and the correction.
ALTER TABLE p4k_import_run_kind DROP CONSTRAINT chk_p4k_import_run_kind_kind;
ALTER TABLE p4k_import_run_kind
    ADD CONSTRAINT chk_p4k_import_run_kind_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL'));
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_kind;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL'));
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_kind;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL'));
ALTER TABLE p4k_correction DROP CONSTRAINT chk_p4k_correction_kind;
ALTER TABLE p4k_correction
    ADD CONSTRAINT chk_p4k_correction_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT',
                        'STARMAP_OBJECT', 'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'REPUTATION_PERK_LIST', 'FACTION_REPUTATION', 'GAME_FACTION',
                        'BLUEPRINT_POOL'));
