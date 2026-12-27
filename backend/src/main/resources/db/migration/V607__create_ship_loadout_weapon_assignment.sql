-- REQ-LOADOUT-010: who fires a top mount in a loadout, stored only where the member set it. It belongs
-- to the slot, not to the part, and is guarded by ship_loadout.equipment_version.

CREATE TABLE ship_loadout_weapon_assignment (
    id         UUID          PRIMARY KEY,
    loadout_id UUID          NOT NULL,
    slot_path  VARCHAR(1000) NOT NULL,
    assignment VARCHAR(16)   NOT NULL,
    CONSTRAINT fk_ship_loadout_weapon_assignment_loadout
        FOREIGN KEY (loadout_id) REFERENCES ship_loadout (id) ON DELETE CASCADE,
    CONSTRAINT ck_ship_loadout_weapon_assignment_slot_path CHECK (btrim(slot_path) <> ''),
    CONSTRAINT ck_ship_loadout_weapon_assignment_assignment
        CHECK (assignment IN ('PILOT', 'OWN_GROUP'))
);

CREATE UNIQUE INDEX uq_ship_loadout_weapon_assignment_slot
    ON ship_loadout_weapon_assignment (loadout_id, lower(slot_path));

COMMENT ON TABLE ship_loadout_weapon_assignment IS
    'Who fires a top mount in a loadout, where the member set it (REQ-LOADOUT-010).';
COMMENT ON COLUMN ship_loadout_weapon_assignment.slot_path IS
    'The port names from the ship down joined with /, compared ignoring case (REQ-LOADOUT-004).';
