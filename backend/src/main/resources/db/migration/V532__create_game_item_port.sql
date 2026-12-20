-- REQ-P4K-112: the ports each item's definition declares, from the reduced catalogue's
-- configurations.itemPorts; written by the P4K import only.

-- One row per declared port, keyed by its container's componentOrdinal and its portOrdinal, since
-- port names can repeat within an item. A null size states no limit. types holds Type or
-- Type.SubType like the loadout port tables; the display names are game texts.
CREATE TABLE game_item_port
(
    game_item_id     UUID         NOT NULL REFERENCES game_item (id) ON DELETE CASCADE,
    container        INTEGER      NOT NULL,
    ordinal          INTEGER      NOT NULL,
    name             VARCHAR(255) NOT NULL,
    display_name_key VARCHAR(255),
    display_name_en  TEXT,
    display_name_de  TEXT,
    min_size         INTEGER,
    max_size         INTEGER,
    types            TEXT[]       NOT NULL,
    flags            TEXT[]       NOT NULL,
    port_tags        TEXT[]       NOT NULL,
    required_tags    TEXT[]       NOT NULL,
    p4k_value_origin VARCHAR(16),
    PRIMARY KEY (game_item_id, container, ordinal),
    CONSTRAINT ck_game_item_port_place CHECK (container >= 0 AND ordinal >= 0),
    CONSTRAINT ck_game_item_port_sizes CHECK (min_size >= 0 AND max_size >= 0),
    CONSTRAINT ck_game_item_port_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);
