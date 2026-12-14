-- REQ-P4K-089: the reputation standings, scopes, contexts and faction reputations of the P4K
-- catalogue, each keyed by its GUID. name and name_de are game texts (REQ-P4K-033); a list keeps
-- the catalogue's order in its position column and leaves out links to records the catalogue lacks.

CREATE TABLE reputation_standing (
    id                  UUID                     PRIMARY KEY,
    p4k_uuid            UUID                     NOT NULL,
    class_name          VARCHAR(255)             NOT NULL,
    record_name         VARCHAR(255),
    name                TEXT,
    name_de             TEXT,
    perk_description    TEXT,
    perk_description_de TEXT,
    min_reputation      BIGINT,
    gated               BOOLEAN,
    drift_reputation    BIGINT,
    drift_time_hours    DOUBLE PRECISION,
    p4k_synced_at       TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id     UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at      TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at       TIMESTAMP WITH TIME ZONE,
    version             BIGINT                   NOT NULL DEFAULT 0,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_reputation_standing_p4k_uuid UNIQUE (p4k_uuid)
);

CREATE INDEX idx_reputation_standing_p4k_seen_run ON reputation_standing (p4k_seen_run_id);

CREATE TABLE reputation_scope (
    id                 UUID                     PRIMARY KEY,
    p4k_uuid           UUID                     NOT NULL,
    class_name         VARCHAR(255)             NOT NULL,
    scope_name         VARCHAR(255),
    name               TEXT,
    name_de            TEXT,
    initial_reputation BIGINT,
    reputation_ceiling BIGINT,
    p4k_synced_at      TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id    UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at     TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at      TIMESTAMP WITH TIME ZONE,
    version            BIGINT                   NOT NULL DEFAULT 0,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_reputation_scope_p4k_uuid UNIQUE (p4k_uuid)
);

CREATE INDEX idx_reputation_scope_p4k_seen_run ON reputation_scope (p4k_seen_run_id);

-- A scope's ladder, lowest standing first.
CREATE TABLE reputation_scope_standing (
    scope_id    UUID    NOT NULL REFERENCES reputation_scope (id) ON DELETE CASCADE,
    position    INTEGER NOT NULL,
    standing_id UUID    NOT NULL REFERENCES reputation_standing (id),
    PRIMARY KEY (scope_id, position)
);

CREATE INDEX idx_reputation_scope_standing_standing ON reputation_scope_standing (standing_id);

CREATE TABLE reputation_context (
    id               UUID                     PRIMARY KEY,
    p4k_uuid         UUID                     NOT NULL,
    class_name       VARCHAR(255)             NOT NULL,
    sort_order_scope VARCHAR(255),
    primary_scope_id UUID                     REFERENCES reputation_scope (id),
    p4k_synced_at    TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id  UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at   TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at    TIMESTAMP WITH TIME ZONE,
    version          BIGINT                   NOT NULL DEFAULT 0,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_reputation_context_p4k_uuid UNIQUE (p4k_uuid)
);

CREATE INDEX idx_reputation_context_p4k_seen_run ON reputation_context (p4k_seen_run_id);
CREATE INDEX idx_reputation_context_primary_scope ON reputation_context (primary_scope_id);

-- The scopes a context shows, in the catalogue's order.
CREATE TABLE reputation_context_scope (
    context_id UUID    NOT NULL REFERENCES reputation_context (id) ON DELETE CASCADE,
    position   INTEGER NOT NULL,
    scope_id   UUID    NOT NULL REFERENCES reputation_scope (id),
    PRIMARY KEY (context_id, position)
);

CREATE INDEX idx_reputation_context_scope_scope ON reputation_context_scope (scope_id);

-- hostility_* and allied_*: the standing of a scope at which the faction turns hostile or counts a
-- player as allied.
CREATE TABLE faction_reputation (
    id                    UUID                     PRIMARY KEY,
    p4k_uuid              UUID                     NOT NULL,
    class_name            VARCHAR(255)             NOT NULL,
    record_name           VARCHAR(255),
    name                  TEXT,
    name_de               TEXT,
    lawful                BOOLEAN,
    npc                   BOOLEAN,
    context_id            UUID                     REFERENCES reputation_context (id),
    hostility_source_type VARCHAR(255),
    hostility_scope_id    UUID                     REFERENCES reputation_scope (id),
    hostility_standing_id UUID                     REFERENCES reputation_standing (id),
    allied_source_type    VARCHAR(255),
    allied_scope_id       UUID                     REFERENCES reputation_scope (id),
    allied_standing_id    UUID                     REFERENCES reputation_standing (id),
    p4k_synced_at         TIMESTAMP WITH TIME ZONE,
    p4k_seen_run_id       UUID                     REFERENCES p4k_import_run (id),
    p4k_deleted_at        TIMESTAMP WITH TIME ZONE,
    p4k_hidden_at         TIMESTAMP WITH TIME ZONE,
    version               BIGINT                   NOT NULL DEFAULT 0,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_faction_reputation_p4k_uuid UNIQUE (p4k_uuid)
);

CREATE INDEX idx_faction_reputation_p4k_seen_run ON faction_reputation (p4k_seen_run_id);
CREATE INDEX idx_faction_reputation_context ON faction_reputation (context_id);
CREATE INDEX idx_faction_reputation_hostility_scope ON faction_reputation (hostility_scope_id);
CREATE INDEX idx_faction_reputation_hostility_standing ON faction_reputation (hostility_standing_id);
CREATE INDEX idx_faction_reputation_allied_scope ON faction_reputation (allied_scope_id);
CREATE INDEX idx_faction_reputation_allied_standing ON faction_reputation (allied_standing_id);

CREATE TABLE faction_reputation_ally (
    faction_reputation_id UUID    NOT NULL REFERENCES faction_reputation (id) ON DELETE CASCADE,
    position              INTEGER NOT NULL,
    ally_id               UUID    NOT NULL REFERENCES faction_reputation (id),
    PRIMARY KEY (faction_reputation_id, position)
);

CREATE INDEX idx_faction_reputation_ally_ally ON faction_reputation_ally (ally_id);

CREATE TABLE faction_reputation_enemy (
    faction_reputation_id UUID    NOT NULL REFERENCES faction_reputation (id) ON DELETE CASCADE,
    position              INTEGER NOT NULL,
    enemy_id              UUID    NOT NULL REFERENCES faction_reputation (id),
    PRIMARY KEY (faction_reputation_id, position)
);

CREATE INDEX idx_faction_reputation_enemy_enemy ON faction_reputation_enemy (enemy_id);

-- The scopes released contracts grant the faction's reputation in, in GUID order.
CREATE TABLE faction_reputation_earned_scope (
    faction_reputation_id UUID    NOT NULL REFERENCES faction_reputation (id) ON DELETE CASCADE,
    position              INTEGER NOT NULL,
    scope_id              UUID    NOT NULL REFERENCES reputation_scope (id),
    PRIMARY KEY (faction_reputation_id, position)
);

CREATE INDEX idx_faction_reputation_earned_scope_scope ON faction_reputation_earned_scope (scope_id);

-- The four kinds join the run, the change report and the review case, whose kind column takes
-- every kind although none of these four opens a case.
ALTER TABLE p4k_import_run_kind DROP CONSTRAINT chk_p4k_import_run_kind_kind;
ALTER TABLE p4k_import_run_kind
    ADD CONSTRAINT chk_p4k_import_run_kind_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION'));
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_kind;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION'));
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_kind;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE',
                        'REPUTATION_STANDING', 'REPUTATION_SCOPE', 'REPUTATION_CONTEXT',
                        'FACTION_REPUTATION'));
