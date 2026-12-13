-- REQ-P4K-031: the reduced p4kx catalogue lists player-controllable exosuits (ATLS) as vehicles of
-- their own kind.
ALTER TABLE ship_type
    DROP CONSTRAINT ck_ship_type_vehicle_kind,
    ADD CONSTRAINT ck_ship_type_vehicle_kind
        CHECK (vehicle_kind IN ('SPACESHIP', 'GROUND_VEHICLE', 'EXOSUIT'));
