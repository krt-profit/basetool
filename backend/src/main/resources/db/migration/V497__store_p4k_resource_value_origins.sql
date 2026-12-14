-- REQ-P4K-085: the origin of each value the P4K import attested in a commodity, resource-group or
-- blueprint-category row, keyed by column name and bound to the value by a digest.
ALTER TABLE material
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_material_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE material_category
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_material_category_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE blueprint_category
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_blueprint_category_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');
