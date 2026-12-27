-- REQ-P4K-034, REQ-MAP-010: the game's navigation icon of a starmap object, e.g. LandingZone or
-- Station, from navIcon of definitions.starmapObjects; written by the P4K import only. NULL is an
-- icon the catalogue has not stated.
ALTER TABLE starmap_object
    ADD COLUMN nav_icon VARCHAR(255);
