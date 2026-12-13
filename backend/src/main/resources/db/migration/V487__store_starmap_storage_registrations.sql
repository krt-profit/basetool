-- REQ-P4K-083: the player storage the game registers for a starmap object, mirrored from the reduced
-- catalogue's placements.locationInventories. storage_slots is NULL for an unregistered object, and
-- storage_inventory_id names the object whose storage this one uses.
ALTER TABLE starmap_object
    ADD COLUMN storage_slots             INTEGER,
    ADD COLUMN storage_visible_to_player BOOLEAN,
    ADD COLUMN storage_lawful            BOOLEAN,
    ADD COLUMN storage_impound_location  BOOLEAN,
    ADD COLUMN storage_inventory_id      UUID REFERENCES starmap_object (id) ON DELETE SET NULL,
    ADD CONSTRAINT ck_starmap_object_storage
        CHECK (COALESCE(storage_slots > 0,
                        num_nonnulls(storage_visible_to_player, storage_lawful,
                                     storage_impound_location) = 0));

CREATE INDEX idx_starmap_object_storage_inventory
    ON starmap_object (storage_inventory_id)
    WHERE storage_inventory_id IS NOT NULL;
