-- REQ-P4K-034: the amenities (names in the catalogue's order), the faction and jurisdiction (record
-- names), the surface radius in metres and the game-text description of a starmap object, from the
-- reduced catalogue's definitions.starmapObjects, definitions.starmapAmenities and
-- placements.starmapPlacements; written by the P4K import only. NULL is a value the catalogue has
-- not stated.
ALTER TABLE starmap_object
    ADD COLUMN amenities      JSONB
        CONSTRAINT ck_starmap_object_amenities_array CHECK (jsonb_typeof(amenities) = 'array'),
    ADD COLUMN affiliation    VARCHAR(255),
    ADD COLUMN jurisdiction   VARCHAR(255),
    ADD COLUMN body_radius    DOUBLE PRECISION,
    ADD COLUMN description    TEXT,
    ADD COLUMN description_de TEXT;
