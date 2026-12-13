-- REQ-P4K-085: the storage-place proposals an admin dismissed for good, one row per starmap object.
-- The proposal list leaves a dismissed object out for as long as the object exists.
CREATE TABLE starmap_storage_proposal_dismissal (
    starmap_object_id UUID        PRIMARY KEY REFERENCES starmap_object (id) ON DELETE CASCADE,
    dismissed_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
