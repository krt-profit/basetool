-- REQ-P4K-031: what a ship's cargo grids hold in SCU, from projections.shipBaseFacts[].cargo of the
-- reduced catalogue: all grids together, workbenches and fabricators, and mined material. NULL is
-- unknown. The purpose of each default grid belongs to its loadout port.
ALTER TABLE ship_type
    ADD COLUMN installed_scu NUMERIC(10, 3),
    ADD COLUMN crafting_scu  NUMERIC(10, 3),
    ADD COLUMN mining_scu    NUMERIC(10, 3);

ALTER TABLE ship_type_loadout_port
    ADD COLUMN cargo_purpose              VARCHAR(16),
    ADD COLUMN cargo_purpose_value_origin VARCHAR(16);

ALTER TABLE ship_type_loadout_port
    ADD CONSTRAINT ck_ship_type_loadout_port_cargo_purpose
        CHECK (cargo_purpose IN ('FREIGHT', 'CRAFTING', 'MINING')),
    ADD CONSTRAINT ck_ship_type_loadout_port_cargo_purpose_origin
        CHECK (cargo_purpose_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));
