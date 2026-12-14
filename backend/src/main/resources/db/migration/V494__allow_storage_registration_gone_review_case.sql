-- STORAGE_REGISTRATION_GONE: an offered storage place whose starmap object the game no longer
-- registers player storage on (REQ-P4K-088).
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_reason;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_reason
        CHECK (reason IN ('UNCLEAR_PLAYABILITY', 'SEEDED_NOT_CREATABLE', 'GUID_CONFLICT',
                          'NAME_CONFLICT', 'PRODUCT_KEY_UNRESOLVED', 'PRODUCT_KEY_AMBIGUOUS',
                          'STARMAP_LINK_AMBIGUOUS', 'STARMAP_LINK_NOT_FOUND',
                          'SHOP_LINK_AMBIGUOUS', 'SHOP_LINK_NOT_FOUND', 'RESOURCE_JOIN_NONE',
                          'RESOURCE_JOIN_SEVERAL', 'NO_RESOURCE_GROUP', 'PLEDGE_AMBIGUOUS',
                          'PLEDGE_NOT_CREATABLE', 'PLEDGE_PLAYABLE_SHIP', 'PLEDGE_RETIRED_ROW',
                          'STORAGE_REGISTRATION_GONE'));
