-- REQ-P4K-034: the largest ship a jump gate admits, from the reduced catalogue's
-- placements.jumpEndpoints joined to configurations.jumpPointConfigurations; written by the P4K
-- import only. NULL is an unknown size.
ALTER TABLE starmap_object
    ADD COLUMN largest_ship_size VARCHAR(2)
        CONSTRAINT ck_starmap_object_largest_ship_size
            CHECK (largest_ship_size IN ('XS', 'S', 'M', 'L', 'XL'));
