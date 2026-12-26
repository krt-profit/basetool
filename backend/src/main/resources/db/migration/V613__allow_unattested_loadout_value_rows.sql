-- A row an APPLY keeps without the catalogue's confirmation has no origin and counts as encrypted.
ALTER TABLE game_item_unstated_draw
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE loadout_factory_part
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
