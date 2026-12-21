-- REQ-P4K-113: the resource types of the P4K catalogue, keyed by their GUID, with their default
-- cargo containers. A container names its entity class by GUID without a foreign key, so an entity
-- the Basetool lacks keeps its slot.

CREATE TABLE resource_type (
    id                         UUID                     PRIMARY KEY,
    p4k_uuid                   UUID                     NOT NULL,
    class_name                 VARCHAR(255)             NOT NULL,
    validate_default_cargo_box BOOLEAN,
    p4k_value_origins          JSONB                    NOT NULL DEFAULT '{}'::jsonb,
    p4k_synced_at              TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id            UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at             TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at              TIMESTAMP WITH TIME ZONE,
    version                    BIGINT                   NOT NULL DEFAULT 0,
    created_at                 TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at                 TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_resource_type_p4k_uuid UNIQUE (p4k_uuid),
    CONSTRAINT ck_resource_type_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object')
);

CREATE INDEX idx_resource_type_p4k_seen_run ON resource_type (p4k_seen_run_id);

-- One default cargo container of a resource type, in the catalogue's order.
CREATE TABLE resource_type_cargo_container (
    resource_type_id  UUID        NOT NULL REFERENCES resource_type (id) ON DELETE CASCADE,
    position          INTEGER     NOT NULL,
    slot              TEXT        NOT NULL,
    entity_class_guid UUID,
    p4k_value_origin  VARCHAR(16),
    PRIMARY KEY (resource_type_id, position),
    CONSTRAINT chk_resource_type_cargo_container_p4k_value_origin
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
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE'));
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_kind;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE'));
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_kind;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE'));
ALTER TABLE p4k_correction DROP CONSTRAINT chk_p4k_correction_kind;
ALTER TABLE p4k_correction
    ADD CONSTRAINT chk_p4k_correction_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT',
                        'STARMAP_OBJECT', 'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'REPUTATION_PERK_LIST', 'FACTION_REPUTATION', 'GAME_FACTION',
                        'BLUEPRINT_POOL', 'CONTRACT', 'CONTRACT_SCENARIO', 'RESOURCE_TYPE'));
