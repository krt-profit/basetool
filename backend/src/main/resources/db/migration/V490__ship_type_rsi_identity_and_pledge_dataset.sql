-- REQ-P4K-086: the RSI identities of a ship type, from p4kx's curated pledge dataset and from the
-- active shipStoreSlugs bindings. An RSI ship id names one ship type; a type may hold several.
CREATE TABLE ship_type_rsi_identity (
    id           UUID                     PRIMARY KEY,
    ship_type_id UUID                     NOT NULL REFERENCES ship_type (id) ON DELETE CASCADE,
    rsi_id       INTEGER                  NOT NULL,
    slug         VARCHAR(200),
    store_name   VARCHAR(200),
    source       VARCHAR(16)              NOT NULL,
    version      BIGINT                   NOT NULL DEFAULT 0,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_ship_type_rsi_identity_rsi_id UNIQUE (rsi_id),
    CONSTRAINT chk_ship_type_rsi_identity_rsi_id CHECK (rsi_id > 0),
    CONSTRAINT chk_ship_type_rsi_identity_source CHECK (source IN ('PLEDGE_DATASET', 'STORE_SLUGS'))
);

CREATE INDEX idx_ship_type_rsi_identity_ship_type ON ship_type_rsi_identity (ship_type_id);
CREATE INDEX idx_ship_type_rsi_identity_slug ON ship_type_rsi_identity (lower(slug));
CREATE INDEX idx_ship_type_rsi_identity_store_name ON ship_type_rsi_identity (lower(store_name));

COMMENT ON TABLE ship_type_rsi_identity IS
    'The RSI identities of a ship type from p4kx''s curated sources (REQ-P4K-086).';
COMMENT ON COLUMN ship_type_rsi_identity.rsi_id IS 'RSI''s Ship Matrix id, unique across ship types.';
COMMENT ON COLUMN ship_type_rsi_identity.slug IS 'RSI''s store slug, the last path segment of the pledge store URL.';
COMMENT ON COLUMN ship_type_rsi_identity.store_name IS 'RSI''s short store name; resolves an Exchange rsiName (REQ-XCH-012).';
COMMENT ON COLUMN ship_type_rsi_identity.source IS 'The source that last wrote the identity: the pledge dataset or a shipStoreSlugs binding.';

-- The dataset's share of the concept mark and RSI's production stage. Only the P4K import writes
-- them; a type the dataset created keeps that fact for the leaving rule.
ALTER TABLE ship_type
    ADD COLUMN rsi_pledge_listed     BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD COLUMN rsi_production_status VARCHAR(16),
    ADD COLUMN rsi_pledge_created    BOOLEAN     NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT chk_ship_type_rsi_production_status
        CHECK (rsi_production_status IN ('IN_CONCEPT', 'IN_PRODUCTION')),
    ADD CONSTRAINT chk_ship_type_rsi_production_status_listed
        CHECK (rsi_production_status IS NULL OR rsi_pledge_listed);

COMMENT ON COLUMN ship_type.rsi_pledge_listed IS
    'Whether the applied pledge dataset lists the type, its share of the concept mark (REQ-P4K-086).';
COMMENT ON COLUMN ship_type.rsi_production_status IS
    'RSI''s production stage of a listed type; NULL for a stage the import does not know.';
COMMENT ON COLUMN ship_type.rsi_pledge_created IS
    'Whether the P4K import created the type from the pledge dataset.';

-- The snapshot stamp of the dataset a run read.
ALTER TABLE p4k_import_run
    ADD COLUMN pledge_source          VARCHAR(512),
    ADD COLUMN pledge_source_revision VARCHAR(100),
    ADD COLUMN pledge_captured_on     DATE,
    ADD COLUMN pledge_reviewed_on     DATE,
    ADD COLUMN pledge_revision        INTEGER;

-- The key a pledge entry matched its row by.
ALTER TABLE p4k_import_change
    ADD COLUMN match_key VARCHAR(16),
    ADD CONSTRAINT chk_p4k_import_change_match_key
        CHECK (match_key IN ('RSI_ID', 'SLUG', 'STORE_NAME'));

-- Whether a type the APPLY moved was listed by the dataset before it.
ALTER TABLE p4k_concept_mark_pending
    ADD COLUMN held_pledge_mark BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN p4k_concept_mark_pending.held_pledge_mark IS
    'Whether the pledge dataset listed the type before the earliest unsettled APPLY that moved it.';

-- The pledge dataset joins the run, the change report and the review list.
ALTER TABLE p4k_import_run_kind DROP CONSTRAINT chk_p4k_import_run_kind_kind;
ALTER TABLE p4k_import_run_kind
    ADD CONSTRAINT chk_p4k_import_run_kind_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE'));
ALTER TABLE p4k_import_change DROP CONSTRAINT chk_p4k_import_change_kind;
ALTER TABLE p4k_import_change
    ADD CONSTRAINT chk_p4k_import_change_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE'));
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_kind;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_kind
        CHECK (kind IN ('MANUFACTURER', 'ITEM', 'SHIP', 'COMMODITY', 'BLUEPRINT', 'STARMAP_OBJECT',
                        'SHOP', 'RESOURCE_GROUP', 'BLUEPRINT_CATEGORY', 'SHIP_PLEDGE'));

-- A pledge entry several rows match, one no row can be created for, one whose row is a playable
-- ship, and one whose row the P4K retired; the case's guid derives from the RSI ship id.
ALTER TABLE p4k_review_case DROP CONSTRAINT chk_p4k_review_case_reason;
ALTER TABLE p4k_review_case
    ADD CONSTRAINT chk_p4k_review_case_reason
        CHECK (reason IN ('UNCLEAR_PLAYABILITY', 'SEEDED_NOT_CREATABLE', 'GUID_CONFLICT',
                          'NAME_CONFLICT', 'PRODUCT_KEY_UNRESOLVED', 'PRODUCT_KEY_AMBIGUOUS',
                          'STARMAP_LINK_AMBIGUOUS', 'STARMAP_LINK_NOT_FOUND',
                          'SHOP_LINK_AMBIGUOUS', 'SHOP_LINK_NOT_FOUND', 'RESOURCE_JOIN_NONE',
                          'RESOURCE_JOIN_SEVERAL', 'NO_RESOURCE_GROUP', 'PLEDGE_AMBIGUOUS',
                          'PLEDGE_NOT_CREATABLE', 'PLEDGE_PLAYABLE_SHIP', 'PLEDGE_RETIRED_ROW'));
