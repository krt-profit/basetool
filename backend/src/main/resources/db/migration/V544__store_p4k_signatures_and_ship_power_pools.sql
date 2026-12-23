-- REQ-P4K-119: the signature of each item with a resource component and the power pools of each ship;
-- written by the P4K import only. NULL is a value the catalogue does not state.
CREATE TABLE game_item_signature (
    game_item_id     UUID NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    online_em        DOUBLE PRECISION,
    online_ir        DOUBLE PRECISION,
    travelling_em    DOUBLE PRECISION,
    travelling_ir    DOUBLE PRECISION,
    p4k_value_origin VARCHAR(16) NOT NULL,
    CONSTRAINT ck_game_item_signature_values
        CHECK (num_nonnulls(online_em, online_ir, travelling_em, travelling_ir) > 0),
    CONSTRAINT ck_game_item_signature_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);

ALTER TABLE ship_type
    ADD COLUMN power_pools JSONB;
