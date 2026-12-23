-- REQ-P4K-119: what each cargo grid item holds, from the reduced catalogue's
-- configurations.facilities; written by the P4K import only. A NULL mining flag or container list is
-- one the catalogue does not state; an empty list is a grid that takes no container.
CREATE TABLE game_item_cargo_grid (
    game_item_id     UUID NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    capacity_scu     DOUBLE PRECISION NOT NULL,
    mining_only      BOOLEAN,
    container_scu    DOUBLE PRECISION[],
    p4k_value_origin VARCHAR(16) NOT NULL,
    CONSTRAINT ck_game_item_cargo_grid_capacity_scu CHECK (capacity_scu >= 0),
    CONSTRAINT ck_game_item_cargo_grid_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);
