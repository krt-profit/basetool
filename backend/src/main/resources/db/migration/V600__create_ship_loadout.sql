-- REQ-LOADOUT-001, REQ-LOADOUT-012, REQ-LOADOUT-015: the named loadouts of a hangar ship. The place
-- is a number from 1 to 10 that no two loadouts of a ship share, so the ship can never hold more
-- than ten. label_version guards the name and the Erkul link; the row version guards nothing a
-- client sees. A loadout goes with its ship.

CREATE TABLE ship_loadout (
    id            UUID                     PRIMARY KEY,
    ship_id       UUID                     NOT NULL,
    place         INTEGER                  NOT NULL,
    name          VARCHAR(60)              NOT NULL,
    erkul_url     VARCHAR(500),
    label_version BIGINT                   NOT NULL DEFAULT 0,
    version       BIGINT                   NOT NULL DEFAULT 0,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT fk_ship_loadout_ship FOREIGN KEY (ship_id) REFERENCES ship (id) ON DELETE CASCADE,
    CONSTRAINT uq_ship_loadout_place UNIQUE (ship_id, place),
    CONSTRAINT ck_ship_loadout_place CHECK (place BETWEEN 1 AND 10),
    CONSTRAINT ck_ship_loadout_name CHECK (btrim(name) <> ''),
    CONSTRAINT ck_ship_loadout_erkul_url
        CHECK (erkul_url ~* '^https://(www\.)?erkul\.games([/?#][!-~]*)?$')
);

CREATE UNIQUE INDEX uq_ship_loadout_name ON ship_loadout (ship_id, lower(name));

COMMENT ON TABLE ship_loadout IS
    'The named loadouts a member keeps for a hangar ship, at most ten per ship (REQ-LOADOUT-001).';
COMMENT ON COLUMN ship_loadout.place IS
    'Which of the ten places of the ship the loadout takes; no order of display.';
COMMENT ON COLUMN ship_loadout.label_version IS
    'Counter of the name and the Erkul link, echoed by the client that changes them.';
