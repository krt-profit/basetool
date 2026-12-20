-- REQ-P4K-109: the contracts, sub contracts and contract scenarios of the P4K catalogue, keyed by
-- their own GUID. Every row is stored, an unreleased one included, with its release flags. A link
-- to another record is its GUID without a foreign key, so a record the Basetool lacks keeps the
-- link; title, description, mission_type, contractor and a place's name are English game texts
-- (REQ-P4K-033).

CREATE TABLE game_contract (
    id                                  UUID                     PRIMARY KEY,
    p4k_uuid                            UUID                     NOT NULL,
    contract_guid                       UUID,
    sub_contract_guid                   UUID,
    debug_name                          VARCHAR(255)             NOT NULL,
    handler                             VARCHAR(255),
    generator_guid                      UUID,
    generator_record_path               TEXT,
    template_guid                       UUID,
    broker_entry_guid                   UUID,
    mission_type_guid                   UUID,
    title                               TEXT,
    description                         TEXT,
    mission_type                        TEXT,
    contractor                          TEXT,
    faction_reputation_guid             UUID,
    giver_faction_reputation_guid       UUID,
    giver_faction_source                VARCHAR(64),
    min_standing_guid                   UUID,
    max_standing_guid                   UUID,
    not_for_release                     BOOLEAN,
    work_in_progress                    BOOLEAN,
    handler_not_for_release             BOOLEAN,
    handler_work_in_progress            BOOLEAN,
    has_personal_cooldown               BOOLEAN,
    personal_cooldown_time              DOUBLE PRECISION,
    personal_cooldown_time_variation    DOUBLE PRECISION,
    abandoned_cooldown_time             DOUBLE PRECISION,
    abandoned_cooldown_time_variation   DOUBLE PRECISION,
    cooldown_layer                      VARCHAR(32),
    time_to_complete                    DOUBLE PRECISION,
    buy_in_amount                       BIGINT,
    can_be_shared                       BOOLEAN,
    can_be_shared_layer                 VARCHAR(32),
    illegal                             BOOLEAN,
    illegal_layer                       VARCHAR(32),
    once_only                           BOOLEAN,
    once_only_layer                     VARCHAR(32),
    max_players_per_instance            INTEGER,
    max_players_per_instance_layer      VARCHAR(32),
    available_in_prison                 BOOLEAN,
    available_in_prison_layer           VARCHAR(32),
    can_reaccept_after_abandoning       BOOLEAN,
    can_reaccept_after_abandoning_layer VARCHAR(32),
    can_reaccept_after_failing          BOOLEAN,
    can_reaccept_after_failing_layer    VARCHAR(32),
    hide_in_mobiglas                    BOOLEAN,
    hide_in_mobiglas_layer              VARCHAR(32),
    offer_locality_guids                UUID[]                   NOT NULL DEFAULT '{}',
    offer_broker_fallback               BOOLEAN,
    location_queries                    JSONB                    NOT NULL DEFAULT '[]'::jsonb,
    location_prerequisites              JSONB                    NOT NULL DEFAULT '[]'::jsonb,
    p4k_value_origins                   JSONB                    NOT NULL DEFAULT '{}'::jsonb,
    p4k_synced_at                       TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id                     UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at                      TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at                       TIMESTAMP WITH TIME ZONE,
    version                             BIGINT                   NOT NULL DEFAULT 0,
    created_at                          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at                          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_game_contract_p4k_uuid UNIQUE (p4k_uuid),
    CONSTRAINT ck_game_contract_location_queries_array
        CHECK (jsonb_typeof(location_queries) = 'array'),
    CONSTRAINT ck_game_contract_location_prerequisites_array
        CHECK (jsonb_typeof(location_prerequisites) = 'array'),
    CONSTRAINT ck_game_contract_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object')
);

CREATE INDEX idx_game_contract_p4k_seen_run ON game_contract (p4k_seen_run_id);
CREATE INDEX idx_game_contract_contract_guid ON game_contract (contract_guid);

-- A starmap object a contract picks a location from, in the catalogue's order.
CREATE TABLE game_contract_pickup_place (
    contract_id         UUID        NOT NULL REFERENCES game_contract (id) ON DELETE CASCADE,
    position            INTEGER     NOT NULL,
    starmap_object_guid UUID,
    object_type         VARCHAR(64),
    name                TEXT,
    p4k_value_origin    VARCHAR(16),
    PRIMARY KEY (contract_id, position),
    CONSTRAINT chk_game_contract_pickup_place_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- A starmap object that offers a contract, in the catalogue's order.
CREATE TABLE game_contract_offer_place (
    contract_id         UUID        NOT NULL REFERENCES game_contract (id) ON DELETE CASCADE,
    position            INTEGER     NOT NULL,
    starmap_object_guid UUID,
    object_type         VARCHAR(64),
    name                TEXT,
    p4k_value_origin    VARCHAR(16),
    PRIMARY KEY (contract_id, position),
    CONSTRAINT chk_game_contract_offer_place_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- A blueprint pool a contract rewards from; the pool is matched by blueprint_pool.p4k_uuid.
CREATE TABLE game_contract_blueprint_reward (
    contract_id      UUID             NOT NULL REFERENCES game_contract (id) ON DELETE CASCADE,
    position         INTEGER          NOT NULL,
    pool_guid        UUID,
    source           VARCHAR(64),
    chance           DOUBLE PRECISION,
    p4k_value_origin VARCHAR(16),
    PRIMARY KEY (contract_id, position),
    CONSTRAINT chk_game_contract_blueprint_reward_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

CREATE INDEX idx_game_contract_blueprint_reward_pool_guid
    ON game_contract_blueprint_reward (pool_guid);

-- Reputation a contract grants in a faction reputation's scope.
CREATE TABLE game_contract_reputation_gain (
    contract_id             UUID        NOT NULL REFERENCES game_contract (id) ON DELETE CASCADE,
    position                INTEGER     NOT NULL,
    faction_reputation_guid UUID,
    scope_guid              UUID,
    amount                  BIGINT,
    p4k_value_origin        VARCHAR(16),
    PRIMARY KEY (contract_id, position),
    CONSTRAINT chk_game_contract_reputation_gain_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- A standing a contract requires or, with exclude, rules out.
CREATE TABLE game_contract_standing_requirement (
    contract_id                       UUID        NOT NULL REFERENCES game_contract (id)
                                                  ON DELETE CASCADE,
    position                          INTEGER     NOT NULL,
    level                             VARCHAR(32),
    exclude                           BOOLEAN,
    include_prerequisite_when_sharing BOOLEAN,
    faction_reputation_guid           UUID,
    scope_guid                        UUID,
    min_standing_guid                 UUID,
    max_standing_guid                 UUID,
    p4k_value_origin                  VARCHAR(16),
    PRIMARY KEY (contract_id, position),
    CONSTRAINT chk_game_contract_standing_requirement_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- A fixed currency reward; max_amount 0 states no upper bound.
CREATE TABLE game_contract_fixed_reward (
    contract_id      UUID        NOT NULL REFERENCES game_contract (id) ON DELETE CASCADE,
    position         INTEGER     NOT NULL,
    currency         VARCHAR(16),
    amount           BIGINT,
    max_amount       BIGINT,
    plus_bonuses     BOOLEAN,
    p4k_value_origin VARCHAR(16),
    PRIMARY KEY (contract_id, position),
    CONSTRAINT chk_game_contract_fixed_reward_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

CREATE TABLE game_contract_scenario (
    id                UUID                     PRIMARY KEY,
    p4k_uuid          UUID                     NOT NULL,
    class_name        VARCHAR(255)             NOT NULL,
    record_path       TEXT,
    p4k_value_origins JSONB                    NOT NULL DEFAULT '{}'::jsonb,
    p4k_synced_at     TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id   UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at    TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at     TIMESTAMP WITH TIME ZONE,
    version           BIGINT                   NOT NULL DEFAULT 0,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_game_contract_scenario_p4k_uuid UNIQUE (p4k_uuid),
    CONSTRAINT ck_game_contract_scenario_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object')
);

CREATE INDEX idx_game_contract_scenario_p4k_seen_run ON game_contract_scenario (p4k_seen_run_id);

-- One reward tier, flattened with its faction and progression; the indices keep the nesting.
CREATE TABLE game_contract_scenario_tier (
    scenario_id              UUID             NOT NULL REFERENCES game_contract_scenario (id)
                                              ON DELETE CASCADE,
    position                 INTEGER          NOT NULL,
    faction_index            INTEGER          NOT NULL,
    faction_guid             UUID,
    faction_reputation_guid  UUID,
    points_as_percent        BOOLEAN,
    progression_index        INTEGER          NOT NULL,
    completion_type          VARCHAR(64),
    min_multiplier_threshold DOUBLE PRECISION,
    tier_index               INTEGER          NOT NULL,
    min_points               BIGINT,
    global_points_multiplier BIGINT,
    badge_to_award           VARCHAR(128),
    blueprint_pool_guids     UUID[]           NOT NULL DEFAULT '{}',
    p4k_value_origin         VARCHAR(16),
    PRIMARY KEY (scenario_id, position),
    CONSTRAINT chk_game_contract_scenario_tier_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- The kinds join the run, the change report, the review case and the correction.
ALTER TABLE p4k_import_run_kind DROP CONSTRAINT chk_p4k_import_run_kind_kind;
ALTER TABLE p4k_import_run_kind
    ADD CONSTRAINT chk_p4k_import_run_kind_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO'));
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_kind;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO'));
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_kind;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO'));
ALTER TABLE p4k_correction DROP CONSTRAINT chk_p4k_correction_kind;
ALTER TABLE p4k_correction
    ADD CONSTRAINT chk_p4k_correction_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT',
                        'STARMAP_OBJECT', 'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'REPUTATION_PERK_LIST', 'FACTION_REPUTATION', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO'));
