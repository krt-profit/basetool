-- REQ-P4K-084, ADR-0370 Amendment 3: the default mounts of an item per vehicle, from the reduced
-- catalogue's items[].defaultMountEditability.byVehicle[].

-- One row per item and vehicle GUID with at least one mount carrying the editable or the
-- uneditable flag word; the counts of several byVehicle rows of one GUID are summed. vehicle_guid is
-- the vehicle's P4K GUID, the ship_type.p4k_uuid of an imported ship type, and has no foreign key:
-- the vehicle may be no ship type of the Basetool. Written by the P4K import only.
CREATE TABLE game_item_default_mount (
    game_item_id    UUID    NOT NULL REFERENCES game_item (id) ON DELETE CASCADE,
    vehicle_guid    UUID    NOT NULL,
    editable_mounts INTEGER NOT NULL,
    fixed_mounts    INTEGER NOT NULL,
    PRIMARY KEY (game_item_id, vehicle_guid),
    CONSTRAINT ck_game_item_default_mount_counts
        CHECK (editable_mounts >= 0 AND fixed_mounts >= 0 AND editable_mounts + fixed_mounts > 0)
);
CREATE INDEX idx_game_item_default_mount_vehicle ON game_item_default_mount (vehicle_guid);
