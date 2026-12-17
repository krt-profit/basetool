-- REQ-P4K-030, ADR-0449: a tool beam's fire mode has a kind of its own and stores its values,
-- written by the P4K import only. NULL where the catalogue states none; the healing dose rate is in
-- thousandths of an SCU per second.
ALTER TABLE game_item_weapon_mode
    DROP CONSTRAINT chk_game_item_weapon_mode_mode_kind,
    ADD CONSTRAINT chk_game_item_weapon_mode_mode_kind CHECK (mode_kind IN
        ('SINGLE', 'RAPID', 'BURST', 'CHARGED', 'BEAM', 'SEQUENCE', 'PARALLEL', 'CONDITIONAL',
         'SALVAGE_REPAIR', 'HEALING', 'GATHERING', 'TRACTOR', 'OTHER')),
    ADD COLUMN health_repair_rate DOUBLE PRECISION,
    ADD COLUMN damage_map_repair_rate DOUBLE PRECISION,
    ADD COLUMN material_efficiency DOUBLE PRECISION,
    ADD COLUMN healing_dose_rate DOUBLE PRECISION,
    ADD COLUMN collection_rate DOUBLE PRECISION,
    ADD CONSTRAINT chk_game_item_weapon_mode_health_repair_rate CHECK (health_repair_rate > 0),
    ADD CONSTRAINT chk_game_item_weapon_mode_damage_map_repair_rate
        CHECK (damage_map_repair_rate > 0),
    ADD CONSTRAINT chk_game_item_weapon_mode_material_efficiency CHECK (material_efficiency > 0),
    ADD CONSTRAINT chk_game_item_weapon_mode_healing_dose_rate CHECK (healing_dose_rate > 0),
    ADD CONSTRAINT chk_game_item_weapon_mode_collection_rate CHECK (collection_rate > 0);
