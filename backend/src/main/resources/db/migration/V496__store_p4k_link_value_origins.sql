-- REQ-P4K-085: the origin of the values of each row only the P4K import writes for a shop's item
-- list, a paint's ships, an item's default mounts and a ship variant group; NULL for a row no APPLY
-- attested.
ALTER TABLE shop_item
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_shop_item_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));

ALTER TABLE ship_type_paint
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_ship_type_paint_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));

ALTER TABLE game_item_default_mount
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_game_item_default_mount_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));

ALTER TABLE ship_type_p4k_variant
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_ship_type_p4k_variant_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));
