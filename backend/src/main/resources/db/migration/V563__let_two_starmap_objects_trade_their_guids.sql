-- A storage place takes over another object's GUID in one UPDATE of both rows (REQ-P4K-116,
-- REQ-P4K-117), which a deferrable constraint checks at the statement's end instead of row by row.
ALTER TABLE starmap_object
    DROP CONSTRAINT uq_starmap_object_p4k_uuid,
    ADD CONSTRAINT uq_starmap_object_p4k_uuid UNIQUE (p4k_uuid) DEFERRABLE INITIALLY IMMEDIATE;
