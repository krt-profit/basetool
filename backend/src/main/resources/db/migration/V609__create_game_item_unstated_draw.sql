-- What an item draws while online without the catalogue stating how much (REQ-P4K-119, REQ-LCALC-004).
CREATE TABLE game_item_unstated_draw (
    game_item_id     UUID        NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    power            BOOLEAN     NOT NULL,
    coolant          BOOLEAN     NOT NULL,
    p4k_value_origin VARCHAR(16) NOT NULL,
    CONSTRAINT ck_game_item_unstated_draw_any CHECK (power OR coolant),
    CONSTRAINT ck_game_item_unstated_draw_p4k_value_origin
        CHECK (p4k_value_origin IN ('ENCRYPTED', 'UNENCRYPTED'))
);
