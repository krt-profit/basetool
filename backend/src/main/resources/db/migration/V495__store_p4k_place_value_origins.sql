-- REQ-P4K-085: the origin of each value the P4K import attested in a starmap object or shop row,
-- keyed by column name and bound to the value by a digest.
ALTER TABLE starmap_object
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_starmap_object_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE shop
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_shop_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');
