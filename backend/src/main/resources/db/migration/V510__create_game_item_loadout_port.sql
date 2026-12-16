-- REQ-P4K-101: each item's own default loadout as a port tree, from the reduced catalogue's item
-- roots in loadouts, with the port's display name in English and German; written by the P4K
-- import only. owner_item_id is the item the tree belongs to, game_item_id the item a port holds.
CREATE TABLE game_item_loadout_port
(
    id               UUID         NOT NULL PRIMARY KEY,
    owner_item_id    UUID         NOT NULL REFERENCES game_item (id) ON DELETE CASCADE,
    parent_id        UUID REFERENCES game_item_loadout_port (id) ON DELETE CASCADE,
    position         INTEGER      NOT NULL,
    name             VARCHAR(255) NOT NULL,
    min_size         INTEGER,
    max_size         INTEGER,
    types            TEXT[]       NOT NULL,
    flags            TEXT[]       NOT NULL,
    required_tags    TEXT[]       NOT NULL,
    display_name_key VARCHAR(255),
    display_name_en  TEXT,
    display_name_de  TEXT,
    source           VARCHAR(16),
    item_guid        UUID,
    game_item_id     UUID REFERENCES game_item (id) ON DELETE SET NULL,
    p4k_value_origin VARCHAR(16),
    CONSTRAINT ck_game_item_loadout_port_source
        CHECK (source IN ('LOADOUT', 'OVERRIDE', 'PORT_DEFAULT', 'UNSET', 'VEHICLE')),
    CONSTRAINT ck_game_item_loadout_port_size CHECK (min_size >= 0 AND max_size >= 0),
    CONSTRAINT ck_game_item_loadout_port_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);
CREATE INDEX idx_game_item_loadout_port_owner ON game_item_loadout_port (owner_item_id);
CREATE INDEX idx_game_item_loadout_port_parent ON game_item_loadout_port (parent_id);
CREATE INDEX idx_game_item_loadout_port_game_item ON game_item_loadout_port (game_item_id);

-- REQ-P4K-101: the digest of the tree the P4K import last wrote for an item.
CREATE TABLE game_item_loadout_digest
(
    game_item_id UUID  NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    digest       BYTEA NOT NULL,
    CONSTRAINT ck_game_item_loadout_digest_length CHECK (octet_length(digest) = 32)
);
