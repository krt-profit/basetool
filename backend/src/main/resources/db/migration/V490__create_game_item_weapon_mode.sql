-- REQ-P4K-030, ADR-0449: a weapon's damage and fire rate per fire mode and ammunition, written by
-- the P4K import only. A value is NULL where the catalogue states none for the mode; every entry
-- carries the origin of the item's stats (REQ-P4K-085).
CREATE TABLE game_item_weapon_mode (
    id                UUID PRIMARY KEY,
    version           BIGINT                   NOT NULL DEFAULT 0,
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    game_item_id      UUID                     NOT NULL REFERENCES game_item (id) ON DELETE CASCADE,
    position          INTEGER                  NOT NULL,
    mode_index        INTEGER                  NOT NULL,
    mode_kind         VARCHAR(16)              NOT NULL,
    ammunition_role   VARCHAR(16),
    pellets           INTEGER,
    damage_per_pellet DOUBLE PRECISION,
    fire_rate         DOUBLE PRECISION,
    p4k_value_origin  VARCHAR(16)              NOT NULL,
    CONSTRAINT uk_game_item_weapon_mode_item_position UNIQUE (game_item_id, position),
    CONSTRAINT chk_game_item_weapon_mode_position CHECK (position >= 0),
    CONSTRAINT chk_game_item_weapon_mode_mode_index CHECK (mode_index >= 0),
    CONSTRAINT chk_game_item_weapon_mode_mode_kind CHECK (mode_kind IN
        ('SINGLE', 'RAPID', 'BURST', 'CHARGED', 'BEAM', 'SEQUENCE', 'PARALLEL', 'CONDITIONAL',
         'OTHER')),
    CONSTRAINT chk_game_item_weapon_mode_ammunition_role CHECK (ammunition_role IN
        ('PRIMARY', 'SECONDARY')),
    CONSTRAINT chk_game_item_weapon_mode_pellets CHECK (pellets > 0),
    CONSTRAINT chk_game_item_weapon_mode_damage CHECK (damage_per_pellet > 0),
    CONSTRAINT chk_game_item_weapon_mode_fire_rate CHECK (fire_rate > 0),
    CONSTRAINT chk_game_item_weapon_mode_p4k_value_origin CHECK (p4k_value_origin IN
        ('UNENCRYPTED', 'ENCRYPTED'))
);
