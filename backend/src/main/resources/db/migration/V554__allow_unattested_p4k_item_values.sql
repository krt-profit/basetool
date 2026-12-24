-- A row an APPLY keeps without the catalogue's confirmation has no origin and counts as encrypted.
ALTER TABLE game_item_weapon_mode
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE game_item_fact
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE game_item_cargo_grid
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE game_item_missile
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE game_item_resource_output
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE game_item_signature
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE game_item_flight_controller
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
ALTER TABLE game_item_pilot_control
    ALTER COLUMN p4k_value_origin DROP NOT NULL;
