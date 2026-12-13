-- REQ-P4K-040: the SHA-256 digest of the port tree the P4K import last wrote for a ship type. An
-- APPLY rewrites a tree only when the digest of the tree it reads differs or none is stored.
CREATE TABLE ship_type_loadout_digest
(
    ship_type_id UUID  NOT NULL PRIMARY KEY REFERENCES ship_type (id) ON DELETE CASCADE,
    digest       BYTEA NOT NULL,
    CONSTRAINT ck_ship_type_loadout_digest_length CHECK (octet_length(digest) = 32)
);
