-- REQ-P4K-119: whether the pilot can fire a turret's or mount's weapons, from the reduced catalogue's
-- configurations.turretHealth; written by the P4K import only. A turret without a statement has no
-- row.
CREATE TABLE game_item_pilot_control (
    game_item_id     UUID NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    vehicle_pilot    BOOLEAN NOT NULL,
    p4k_value_origin VARCHAR(16) NOT NULL,
    CONSTRAINT ck_game_item_pilot_control_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);
