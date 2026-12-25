-- REQ-P4K-119: a missile's explosion, what a component generates and the details of a fire mode the
-- loadout calculator reads; written by the P4K import only. NULL is a value the catalogue does not
-- state.
CREATE TABLE game_item_missile (
    game_item_id       UUID NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    damage_physical     DOUBLE PRECISION,
    damage_energy       DOUBLE PRECISION,
    damage_distortion   DOUBLE PRECISION,
    damage_thermal      DOUBLE PRECISION,
    damage_biochemical  DOUBLE PRECISION,
    damage_stun         DOUBLE PRECISION,
    min_radius         DOUBLE PRECISION,
    max_radius         DOUBLE PRECISION,
    p4k_value_origin   VARCHAR(16) NOT NULL,
    CONSTRAINT ck_game_item_missile_values
        CHECK (num_nonnulls(damage_physical, damage_energy, damage_distortion, damage_thermal,
                            damage_biochemical, damage_stun, min_radius, max_radius) > 0),
    CONSTRAINT ck_game_item_missile_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

CREATE TABLE game_item_resource_output (
    game_item_id     UUID NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    power            DOUBLE PRECISION,
    power_unit       VARCHAR(32),
    coolant          DOUBLE PRECISION,
    coolant_unit     VARCHAR(32),
    p4k_value_origin VARCHAR(16) NOT NULL,
    CONSTRAINT ck_game_item_resource_output_values CHECK (num_nonnulls(power, coolant) > 0),
    CONSTRAINT ck_game_item_resource_output_power
        CHECK ((power IS NULL) = (power_unit IS NULL)),
    CONSTRAINT ck_game_item_resource_output_coolant
        CHECK ((coolant IS NULL) = (coolant_unit IS NULL)),
    CONSTRAINT ck_game_item_resource_output_power_unit CHECK (power_unit IN
        ('POWER_SEGMENT', 'SRU_PER_SECOND', 'CENTI_SRU_PER_SECOND', 'MICRO_SRU_PER_SECOND')),
    CONSTRAINT ck_game_item_resource_output_coolant_unit CHECK (coolant_unit IN
        ('POWER_SEGMENT', 'SRU_PER_SECOND', 'CENTI_SRU_PER_SECOND', 'MICRO_SRU_PER_SECOND')),
    CONSTRAINT ck_game_item_resource_output_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

ALTER TABLE game_item_weapon_mode
    ADD COLUMN details JSONB;
