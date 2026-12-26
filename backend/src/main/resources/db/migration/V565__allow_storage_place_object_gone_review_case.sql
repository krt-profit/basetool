-- STORAGE_PLACE_OBJECT_GONE: the starmap object of an offered storage place left the game, apart
-- from an object the game still has without player storage (REQ-P4K-088).
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_reason;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_reason
        CHECK (reason IN ('UNCLEAR_PLAYABILITY', 'SEEDED_NOT_CREATABLE', 'GUID_CONFLICT',
                          'NAME_CONFLICT', 'PRODUCT_KEY_UNRESOLVED', 'PRODUCT_KEY_AMBIGUOUS',
                          'STARMAP_LINK_AMBIGUOUS', 'STARMAP_LINK_NOT_FOUND',
                          'STARMAP_LINK_PROTECTED', 'SHOP_LINK_AMBIGUOUS', 'SHOP_LINK_NOT_FOUND',
                          'RESOURCE_JOIN_NONE', 'RESOURCE_JOIN_SEVERAL', 'NO_RESOURCE_GROUP',
                          'PLEDGE_AMBIGUOUS', 'PLEDGE_NOT_CREATABLE', 'PLEDGE_PLAYABLE_SHIP',
                          'PLEDGE_RETIRED_ROW', 'STORAGE_REGISTRATION_GONE',
                          'STORAGE_PLACE_OBJECT_GONE', 'CORRECTION_SOURCE_FIXED',
                          'CORRECTION_RAW_CHANGED', 'CORRECTION_TARGET_MISSING',
                          'SCMDB_ENTRY_UNMAPPED',
                          'SCMDB_CURATOR_DIFFERS', 'SCMDB_DISABLED_CHANGED',
                          'FACTION_LINK_AMBIGUOUS', 'FACTION_LINK_NOT_FOUND'));
