-- REQ-P4K-100: the capacity of each fuel tank item, from the reduced catalogue's
-- configurations.resourceContainers; written by the P4K import only.
CREATE TABLE game_item_fuel_capacity (
    game_item_id     UUID             NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    capacity_scu     DOUBLE PRECISION NOT NULL,
    p4k_value_origin VARCHAR(16),
    CONSTRAINT ck_game_item_fuel_capacity_positive CHECK (capacity_scu > 0),
    CONSTRAINT ck_game_item_fuel_capacity_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- REQ-P4K-031: the P4K import alone writes a ship's fuel capacity in SCU; values of another
-- source use other units.
UPDATE ship_type
SET fuel_quantum  = NULL,
    fuel_hydrogen = NULL
WHERE fuel_quantum IS NOT NULL
   OR fuel_hydrogen IS NOT NULL;
