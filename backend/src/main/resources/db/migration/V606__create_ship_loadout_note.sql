-- REQ-LOADOUT-009: a member's private notes on the slots of a loadout. A note belongs to the slot, not
-- to the part, so it stands beside ship_loadout_entry and stays when the slot's entry goes. version
-- guards each note on its own.

CREATE TABLE ship_loadout_note (
    id         UUID          PRIMARY KEY,
    loadout_id UUID          NOT NULL,
    slot_path  VARCHAR(1000) NOT NULL,
    note       VARCHAR(2000) NOT NULL,
    version    BIGINT        NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_ship_loadout_note_loadout
        FOREIGN KEY (loadout_id) REFERENCES ship_loadout (id) ON DELETE CASCADE,
    CONSTRAINT ck_ship_loadout_note_slot_path CHECK (btrim(slot_path) <> ''),
    CONSTRAINT ck_ship_loadout_note_note CHECK (btrim(note) <> '')
);

CREATE UNIQUE INDEX uq_ship_loadout_note_slot ON ship_loadout_note (loadout_id, lower(slot_path));

COMMENT ON TABLE ship_loadout_note IS
    'Private notes on loadout slots, read by the owner only (REQ-LOADOUT-009).';
COMMENT ON COLUMN ship_loadout_note.slot_path IS
    'The port names from the ship down joined with /, compared ignoring case (REQ-LOADOUT-004).';
