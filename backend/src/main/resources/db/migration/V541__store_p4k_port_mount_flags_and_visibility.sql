-- REQ-P4K-040, REQ-P4K-101: a port's mount flags and visibility as p4kx classifies them, written by
-- the P4K import only. The tree digest covers them, so the next APPLY rewrites every tree its
-- catalogue lists. The visibility keeps an origin of its own, because p4kx marks it apart from the
-- port's other cells.
ALTER TABLE ship_type_loadout_port
    ADD COLUMN mount_editability       VARCHAR(16),
    ADD COLUMN mount_swap_only         BOOLEAN,
    ADD COLUMN visibility              VARCHAR(16),
    ADD COLUMN visibility_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_ship_type_loadout_port_mount_editability
        CHECK (mount_editability IN ('EDITABLE', 'UNEDITABLE', 'CONFLICTING', 'PRESENT_UNMARKED')),
    ADD CONSTRAINT ck_ship_type_loadout_port_visibility
        CHECK (visibility IN ('VISIBLE', 'INVISIBLE', 'UNSPECIFIED')),
    ADD CONSTRAINT ck_ship_type_loadout_port_visibility_value_origin
        CHECK (visibility_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));
ALTER TABLE game_item_loadout_port
    ADD COLUMN mount_editability       VARCHAR(16),
    ADD COLUMN mount_swap_only         BOOLEAN,
    ADD COLUMN visibility              VARCHAR(16),
    ADD COLUMN visibility_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_game_item_loadout_port_mount_editability
        CHECK (mount_editability IN ('EDITABLE', 'UNEDITABLE', 'CONFLICTING', 'PRESENT_UNMARKED')),
    ADD CONSTRAINT ck_game_item_loadout_port_visibility
        CHECK (visibility IN ('VISIBLE', 'INVISIBLE', 'UNSPECIFIED')),
    ADD CONSTRAINT ck_game_item_loadout_port_visibility_value_origin
        CHECK (visibility_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));
