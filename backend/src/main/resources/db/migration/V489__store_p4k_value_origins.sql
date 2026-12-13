-- REQ-P4K-085: the origin of each value the P4K import attested in a row, keyed by column name and
-- bound to the value by a digest; a stat row's P4K value carries its origin in its own column.
ALTER TABLE game_item
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_game_item_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE manufacturer
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_manufacturer_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE game_item_stat
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_game_item_stat_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED')),
    ADD CONSTRAINT ck_game_item_stat_p4k_value_origin_source
        CHECK (p4k_value_origin IS NULL OR source = 'P4K');
