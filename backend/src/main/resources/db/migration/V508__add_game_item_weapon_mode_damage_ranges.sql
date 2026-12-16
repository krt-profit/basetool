-- REQ-P4K-030, ADR-0449: a beam's damage ranges in metres, written by the P4K import only. NULL
-- where the catalogue states none; the zero-damage range never lies below the full-damage range.
ALTER TABLE game_item_weapon_mode
    ADD COLUMN full_damage_range DOUBLE PRECISION,
    ADD COLUMN zero_damage_range DOUBLE PRECISION,
    ADD CONSTRAINT chk_game_item_weapon_mode_full_damage_range CHECK (full_damage_range > 0),
    ADD CONSTRAINT chk_game_item_weapon_mode_zero_damage_range CHECK (zero_damage_range > 0),
    ADD CONSTRAINT chk_game_item_weapon_mode_damage_range_order
        CHECK (zero_damage_range >= full_damage_range);
