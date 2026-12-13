-- REQ-P4K-085: the origin of each value the P4K import attested in a ship type row, keyed by column
-- name and bound to the value by a digest; a loadout port carries the origin of its values in its
-- own column.
ALTER TABLE ship_type
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_ship_type_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE ship_type_loadout_port
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_ship_type_loadout_port_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));
