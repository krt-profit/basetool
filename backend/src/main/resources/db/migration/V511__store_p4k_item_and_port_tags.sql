-- REQ-P4K-102: the tags of each item's attachment, from the reduced catalogue's definitions.items;
-- written by the P4K import only.
CREATE TABLE game_item_tags
(
    game_item_id     UUID   NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    tags             TEXT[] NOT NULL,
    required_tags    TEXT[] NOT NULL,
    p4k_value_origin VARCHAR(16),
    CONSTRAINT ck_game_item_tags_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

-- REQ-P4K-102: the tags a port offers. The tree digest covers them, so the next APPLY rewrites
-- every tree its catalogue lists and fills them.
ALTER TABLE ship_type_loadout_port
    ADD COLUMN port_tags TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE ship_type_loadout_port
    ALTER COLUMN port_tags DROP DEFAULT;
ALTER TABLE game_item_loadout_port
    ADD COLUMN port_tags TEXT[] NOT NULL DEFAULT '{}';
ALTER TABLE game_item_loadout_port
    ALTER COLUMN port_tags DROP DEFAULT;
