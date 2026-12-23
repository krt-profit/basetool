ALTER TABLE starmap_object
    DROP CONSTRAINT ck_starmap_object_largest_ship_size;

ALTER TABLE starmap_object
    ALTER COLUMN largest_ship_size TYPE VARCHAR(4);

ALTER TABLE starmap_object
    ADD CONSTRAINT ck_starmap_object_largest_ship_size
        CHECK (largest_ship_size IN ('TINY', 'XS', 'S', 'M', 'L', 'XL'));
