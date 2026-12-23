-- REQ-P4K-086: since when a live UEX city or space station is without a storage place, for the
-- gauge basetool_catalogue_uex_place_unconfirmed_oldest_age_seconds. The UEX sync restarts it when a
-- row goes live, the deletion of a storage place when the row loses it.
ALTER TABLE city
    ADD COLUMN storage_place_missing_since TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now();
ALTER TABLE space_station
    ADD COLUMN storage_place_missing_since TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now();

UPDATE city SET storage_place_missing_since = created_at WHERE created_at IS NOT NULL;
UPDATE space_station SET storage_place_missing_since = created_at WHERE created_at IS NOT NULL;
