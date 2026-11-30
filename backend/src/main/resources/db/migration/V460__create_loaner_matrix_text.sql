-- REQ-HANGAR-027: every distinct ship and loaner text of the kept loaner matrix revisions, with
-- the administrator's resolution and an optimistic counter of its own.
CREATE TABLE loaner_matrix_text (
    id UUID PRIMARY KEY,
    version BIGINT NOT NULL,
    kind VARCHAR(8) NOT NULL,
    text VARCHAR(200) NOT NULL,
    resolution VARCHAR(16) NOT NULL,
    CONSTRAINT uq_loaner_matrix_text UNIQUE (kind, text),
    CONSTRAINT ck_loaner_matrix_text_kind CHECK (kind IN ('SHIP', 'LOANER')),
    CONSTRAINT ck_loaner_matrix_text_resolution
        CHECK (resolution IN ('OPEN', 'CONFIRMED', 'IGNORED'))
);

-- The ship types a confirmed text maps to; a ship-type merge moves them (REQ-DATA-042).
CREATE TABLE loaner_matrix_text_ship_type (
    text_id UUID NOT NULL REFERENCES loaner_matrix_text (id) ON DELETE CASCADE,
    ship_type_id UUID NOT NULL REFERENCES ship_type (id),
    PRIMARY KEY (text_id, ship_type_id)
);

CREATE INDEX idx_loaner_matrix_text_ship_type_ship_type
    ON loaner_matrix_text_ship_type (ship_type_id);

INSERT INTO loaner_matrix_text (id, version, kind, text, resolution)
SELECT gen_random_uuid(), 0, 'SHIP', texts.ship_text, 'OPEN'
FROM (SELECT DISTINCT ship_text FROM loaner_matrix_row) texts;

INSERT INTO loaner_matrix_text (id, version, kind, text, resolution)
SELECT gen_random_uuid(), 0, 'LOANER', texts.loaner_text, 'OPEN'
FROM (SELECT DISTINCT loaner_text FROM loaner_matrix_row_loaner) texts;
