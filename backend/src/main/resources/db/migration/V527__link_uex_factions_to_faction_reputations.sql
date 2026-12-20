-- REQ-P4K-110: a P4K faction reputation links to a UEX faction. uex_faction_link_manual marks an
-- admin's link or clear, which no APPLY overwrites.
ALTER TABLE faction_reputation
    ADD COLUMN uex_faction_id          UUID    REFERENCES faction (id) ON DELETE SET NULL,
    ADD COLUMN uex_faction_link_manual BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_faction_reputation_uex_faction ON faction_reputation (uex_faction_id);

-- A faction reputation the APPLY links to several UEX factions or to none; the case's guid is the
-- faction reputation's p4k_uuid.
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_reason;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_reason
        CHECK (reason IN ('UNCLEAR_PLAYABILITY', 'SEEDED_NOT_CREATABLE', 'GUID_CONFLICT',
                          'NAME_CONFLICT', 'PRODUCT_KEY_UNRESOLVED', 'PRODUCT_KEY_AMBIGUOUS',
                          'STARMAP_LINK_AMBIGUOUS', 'STARMAP_LINK_NOT_FOUND',
                          'SHOP_LINK_AMBIGUOUS', 'SHOP_LINK_NOT_FOUND', 'RESOURCE_JOIN_NONE',
                          'RESOURCE_JOIN_SEVERAL', 'NO_RESOURCE_GROUP', 'PLEDGE_AMBIGUOUS',
                          'PLEDGE_NOT_CREATABLE', 'PLEDGE_PLAYABLE_SHIP', 'PLEDGE_RETIRED_ROW',
                          'STORAGE_REGISTRATION_GONE', 'CORRECTION_SOURCE_FIXED',
                          'CORRECTION_RAW_CHANGED', 'CORRECTION_TARGET_MISSING',
                          'SCMDB_ENTRY_UNMAPPED', 'SCMDB_CURATOR_DIFFERS',
                          'SCMDB_DISABLED_CHANGED', 'FACTION_LINK_AMBIGUOUS',
                          'FACTION_LINK_NOT_FOUND'));
