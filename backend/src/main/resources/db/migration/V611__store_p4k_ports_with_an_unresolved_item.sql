-- A port whose default item the export names without finding its GUID (REQ-P4K-040, REQ-P4K-101).
ALTER TABLE ship_type_loadout_port
    ADD COLUMN item_unresolved BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE game_item_loadout_port
    ADD COLUMN item_unresolved BOOLEAN NOT NULL DEFAULT FALSE;
