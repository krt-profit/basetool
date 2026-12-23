-- REQ-LOADOUT-007, REQ-LOADOUT-017: how the member got the part of a slot and, for a crafted one, its
-- blueprint and the qualities that differ from 500. blueprint_guid is the P4K GUID without a foreign
-- key, since a value stays while a Build lacks the recipe. qualities is a list of
-- {position, quality}, whose position is the recipe position of the P4K catalogue (REQ-P4K-027). An
-- emptied slot has no acquisition.

ALTER TABLE ship_loadout_entry
    ADD COLUMN acquisition VARCHAR(16),
    ADD COLUMN blueprint_guid UUID,
    ADD COLUMN qualities JSONB NOT NULL DEFAULT '[]';

UPDATE ship_loadout_entry SET acquisition = 'UNKNOWN' WHERE item_id IS NOT NULL;

ALTER TABLE ship_loadout_entry
    ADD CONSTRAINT ck_ship_loadout_entry_acquisition
        CHECK (acquisition IN ('PURCHASED', 'CRAFTED', 'PLEDGE', 'LOOTED', 'UNKNOWN')),
    ADD CONSTRAINT ck_ship_loadout_entry_part_acquired
        CHECK ((item_id IS NULL) = (acquisition IS NULL)),
    ADD CONSTRAINT ck_ship_loadout_entry_blueprint
        CHECK (blueprint_guid IS NULL OR acquisition IS NOT DISTINCT FROM 'CRAFTED'),
    ADD CONSTRAINT ck_ship_loadout_entry_qualities
        CHECK (qualities = '[]' OR blueprint_guid IS NOT NULL);

COMMENT ON COLUMN ship_loadout_entry.acquisition IS
    'How the member got the part, or null for a slot the member emptied (REQ-LOADOUT-007).';
COMMENT ON COLUMN ship_loadout_entry.blueprint_guid IS
    'The P4K GUID of the blueprint a crafted part was made from, or null when none is known.';
COMMENT ON COLUMN ship_loadout_entry.qualities IS
    'The qualities per recipe position; a position without one was made at 500.';
