-- What the catalogue states about the factory parts of player ships that have no game_item, by game
-- GUID (REQ-P4K-123). A part the export mounts but does not define has a row without values.
CREATE TABLE loadout_factory_part (
    item_guid        UUID        NOT NULL PRIMARY KEY,
    defined          BOOLEAN     NOT NULL,
    p4k_type         VARCHAR(255),
    p4k_sub_type     VARCHAR(255),
    p4k_size         INTEGER,
    part_values      JSONB       NOT NULL,
    p4k_value_origin VARCHAR(16) NOT NULL,
    CONSTRAINT ck_loadout_factory_part_defined
        CHECK (defined OR (p4k_type IS NULL AND p4k_sub_type IS NULL AND p4k_size IS NULL)),
    CONSTRAINT ck_loadout_factory_part_p4k_value_origin
        CHECK (p4k_value_origin IN ('ENCRYPTED', 'UNENCRYPTED'))
);
