-- REQ-LOADOUT-003, REQ-LOADOUT-011, REQ-LOADOUT-013, REQ-LOADOUT-015: what a loadout sets on the
-- slots of its ship. A slot without a row follows the default loadout; a row without an item leaves
-- its slot explicitly empty. equipment_version guards the slots and the paint together, since a swap
-- changes the slots below it. build_version is the Build the equipment was last saved with. The
-- items have no ON DELETE action: a merge moves the references before it retires a row.

ALTER TABLE ship_loadout
    ADD COLUMN equipment_version BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN paint_item_id UUID REFERENCES game_item (id),
    ADD COLUMN build_version VARCHAR(64);

CREATE INDEX idx_ship_loadout_paint_item ON ship_loadout (paint_item_id);

CREATE TABLE ship_loadout_entry (
    id         UUID          PRIMARY KEY,
    loadout_id UUID          NOT NULL,
    slot_path  VARCHAR(1000) NOT NULL,
    item_id    UUID,
    CONSTRAINT fk_ship_loadout_entry_loadout
        FOREIGN KEY (loadout_id) REFERENCES ship_loadout (id) ON DELETE CASCADE,
    CONSTRAINT fk_ship_loadout_entry_item FOREIGN KEY (item_id) REFERENCES game_item (id),
    CONSTRAINT ck_ship_loadout_entry_slot_path CHECK (btrim(slot_path) <> '')
);

CREATE UNIQUE INDEX uq_ship_loadout_entry_slot ON ship_loadout_entry (loadout_id, lower(slot_path));
CREATE INDEX idx_ship_loadout_entry_item ON ship_loadout_entry (item_id);

COMMENT ON COLUMN ship_loadout.equipment_version IS
    'Counter of the slots and the paint, echoed by the client that changes them (REQ-LOADOUT-015).';
COMMENT ON COLUMN ship_loadout.build_version IS
    'The Build of the last applied P4K import when the equipment was last saved (REQ-LOADOUT-013).';
COMMENT ON TABLE ship_loadout_entry IS
    'The slots a member set in a loadout, one row per slot (REQ-LOADOUT-003).';
COMMENT ON COLUMN ship_loadout_entry.slot_path IS
    'The port names from the ship down joined with /, compared ignoring case (REQ-LOADOUT-004).';
COMMENT ON COLUMN ship_loadout_entry.item_id IS
    'The part in the slot, or null for a slot the member emptied.';
