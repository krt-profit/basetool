-- REQ-P4K-090: the perk lists and the factions of the P4K catalogue, each keyed by its GUID. name,
-- name_de, description and description_de are game texts (REQ-P4K-033); a list keeps the
-- catalogue's order in its position column and leaves out links to records the catalogue lacks.

CREATE TABLE reputation_perk_list (
    id              UUID                     PRIMARY KEY,
    p4k_uuid        UUID                     NOT NULL,
    class_name      VARCHAR(255)             NOT NULL,
    p4k_synced_at   TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at  TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at   TIMESTAMP WITH TIME ZONE,
    version         BIGINT                   NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_reputation_perk_list_p4k_uuid UNIQUE (p4k_uuid)
);

CREATE INDEX idx_reputation_perk_list_p4k_seen_run ON reputation_perk_list (p4k_seen_run_id);

-- One reward a player earns at a standing of a scope.
CREATE TABLE reputation_perk (
    reputation_perk_list_id UUID         NOT NULL REFERENCES reputation_perk_list (id) ON DELETE CASCADE,
    position                INTEGER      NOT NULL,
    scope_id                UUID         REFERENCES reputation_scope (id),
    standing_id             UUID         REFERENCES reputation_standing (id),
    perk_type               VARCHAR(255),
    perk_name               VARCHAR(255),
    name                    TEXT,
    name_de                 TEXT,
    description             TEXT,
    description_de          TEXT,
    reward_item_id          UUID         REFERENCES game_item (id) ON DELETE SET NULL,
    PRIMARY KEY (reputation_perk_list_id, position)
);

CREATE INDEX idx_reputation_perk_scope ON reputation_perk (scope_id);
CREATE INDEX idx_reputation_perk_standing ON reputation_perk (standing_id);
CREATE INDEX idx_reputation_perk_reward_item ON reputation_perk (reward_item_id);

CREATE TABLE faction_reputation_perk_list (
    faction_reputation_id UUID    NOT NULL REFERENCES faction_reputation (id) ON DELETE CASCADE,
    position              INTEGER NOT NULL,
    perk_list_id          UUID    NOT NULL REFERENCES reputation_perk_list (id),
    PRIMARY KEY (faction_reputation_id, position)
);

CREATE INDEX idx_faction_reputation_perk_list_perk_list ON faction_reputation_perk_list (perk_list_id);

CREATE TABLE game_faction (
    id                      UUID                     PRIMARY KEY,
    p4k_uuid                UUID                     NOT NULL,
    class_name              VARCHAR(255)             NOT NULL,
    name                    TEXT,
    name_de                 TEXT,
    faction_type            VARCHAR(32),
    default_reaction        VARCHAR(32),
    able_to_arrest          BOOLEAN,
    polices_lawful_trespass BOOLEAN,
    polices_criminality     BOOLEAN,
    no_legal_rights         BOOLEAN,
    faction_reputation_id   UUID                     REFERENCES faction_reputation (id),
    p4k_synced_at           TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id         UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at          TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at           TIMESTAMP WITH TIME ZONE,
    version                 BIGINT                   NOT NULL DEFAULT 0,
    created_at              TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at              TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_game_faction_p4k_uuid UNIQUE (p4k_uuid),
    CONSTRAINT chk_game_faction_faction_type
        CHECK (faction_type IN ('LAWFUL', 'UNLAWFUL', 'PRIVATE_SECURITY', 'LAW_ENFORCEMENT')),
    CONSTRAINT chk_game_faction_default_reaction
        CHECK (default_reaction IN ('FRIENDLY', 'NEUTRAL', 'HOSTILE'))
);

CREATE INDEX idx_game_faction_p4k_seen_run ON game_faction (p4k_seen_run_id);
CREATE INDEX idx_game_faction_faction_reputation ON game_faction (faction_reputation_id);

CREATE TABLE game_faction_ally (
    game_faction_id UUID    NOT NULL REFERENCES game_faction (id) ON DELETE CASCADE,
    position        INTEGER NOT NULL,
    ally_id         UUID    NOT NULL REFERENCES game_faction (id),
    PRIMARY KEY (game_faction_id, position)
);

CREATE INDEX idx_game_faction_ally_ally ON game_faction_ally (ally_id);

CREATE TABLE game_faction_enemy (
    game_faction_id UUID    NOT NULL REFERENCES game_faction (id) ON DELETE CASCADE,
    position        INTEGER NOT NULL,
    enemy_id        UUID    NOT NULL REFERENCES game_faction (id),
    PRIMARY KEY (game_faction_id, position)
);

CREATE INDEX idx_game_faction_enemy_enemy ON game_faction_enemy (enemy_id);

-- Whether the faction tolerates fire from a player it has the given reaction to.
CREATE TABLE game_faction_friendly_fire (
    game_faction_id     UUID        NOT NULL REFERENCES game_faction (id) ON DELETE CASCADE,
    position            INTEGER     NOT NULL,
    reaction            VARCHAR(32),
    allow_friendly_fire BOOLEAN,
    PRIMARY KEY (game_faction_id, position),
    CONSTRAINT chk_game_faction_friendly_fire_reaction
        CHECK (reaction IN ('FRIENDLY', 'NEUTRAL', 'HOSTILE'))
);

-- The two kinds join the run, the change report and the review case, whose kind column takes
-- every kind although neither opens a case.
ALTER TABLE p4k_import_run_kind DROP CONSTRAINT chk_p4k_import_run_kind_kind;
ALTER TABLE p4k_import_run_kind
    ADD CONSTRAINT chk_p4k_import_run_kind_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION'));
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_kind;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION'));
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_kind;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION', 'REPUTATION_PERK_LIST', 'GAME_FACTION'));
