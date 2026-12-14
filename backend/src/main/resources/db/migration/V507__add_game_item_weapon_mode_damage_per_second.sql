-- REQ-P4K-030, ADR-0449: a beam mode's damage per second, summed over its damage types, written by
-- the P4K import only. NULL where the catalogue states none, so a projectile entry leaves it NULL.
ALTER TABLE game_item_weapon_mode
    ADD COLUMN damage_per_second DOUBLE PRECISION,
    ADD CONSTRAINT chk_game_item_weapon_mode_damage_per_second CHECK (damage_per_second > 0);
