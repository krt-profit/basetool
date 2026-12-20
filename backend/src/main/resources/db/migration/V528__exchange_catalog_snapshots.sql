CREATE TABLE exchange_catalog_version (
    id             UUID         PRIMARY KEY,
    domain         VARCHAR(32)  NOT NULL,
    variant        VARCHAR(16)  NOT NULL,
    version        BIGINT       NOT NULL,
    content_digest BYTEA        NOT NULL,
    entry          JSONB        NOT NULL,
    row_count      INTEGER      NOT NULL,
    page_count     INTEGER      NOT NULL,
    max_page_bytes INTEGER      NOT NULL,
    built_at       TIMESTAMPTZ  NOT NULL,
    superseded_at  TIMESTAMPTZ,
    CONSTRAINT uq_exchange_catalog_version UNIQUE (domain, variant, version),
    CONSTRAINT ck_exchange_catalog_version_domain CHECK (domain IN ('MANUFACTURERS')),
    CONSTRAINT ck_exchange_catalog_version_variant CHECK (variant IN ('PUBLIC', 'MEMBER')),
    CONSTRAINT ck_exchange_catalog_version_positive CHECK (version > 0),
    CONSTRAINT ck_exchange_catalog_version_pages CHECK (page_count > 0 AND row_count >= 0)
);

-- Serves the retention sweep's range scan; the current version of a pair is the one without it.
CREATE INDEX ix_exchange_catalog_version_superseded
    ON exchange_catalog_version (superseded_at)
    WHERE superseded_at IS NOT NULL;

COMMENT ON TABLE exchange_catalog_version IS
    'One built snapshot version of a catalogue domain and variant; the current one has no superseded_at, a superseded one stays readable for seven days (REQ-CATX-005, REQ-CATX-006, REQ-CATX-007).';

COMMENT ON COLUMN exchange_catalog_version.content_digest IS
    'SHA-256 over the rows and redirects the version delivers; a build whose digest equals the current version''s adds no version (REQ-CATX-006).';

COMMENT ON COLUMN exchange_catalog_version.entry IS
    'The complete entry point document as built (REQ-CATX-004).';

CREATE TABLE exchange_catalog_page (
    version_id UUID    NOT NULL REFERENCES exchange_catalog_version (id) ON DELETE CASCADE,
    page_no    INTEGER NOT NULL,
    body       BYTEA   NOT NULL,
    byte_size  INTEGER NOT NULL,
    row_count  INTEGER NOT NULL,
    PRIMARY KEY (version_id, page_no),
    CONSTRAINT ck_exchange_catalog_page_no CHECK (page_no > 0)
);

COMMENT ON TABLE exchange_catalog_page IS
    'One immutable page of a catalogue snapshot version, its UTF-8 JSON body as served (REQ-CATX-005).';

CREATE TABLE manufacturer_redirect (
    id           UUID                     PRIMARY KEY,
    canonical_id UUID                     NOT NULL REFERENCES manufacturer (id),
    version      BIGINT                   NOT NULL DEFAULT 0,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT chk_manufacturer_redirect_distinct CHECK (id <> canonical_id)
);

CREATE INDEX idx_manufacturer_redirect_canonical ON manufacturer_redirect (canonical_id);

COMMENT ON TABLE manufacturer_redirect IS
    'The id of a merged manufacturer as an alias of the one that stays; the exchange catalogue publishes it as a redirect (REQ-CATX-008).';

ALTER TABLE exchange_client_capability DROP CONSTRAINT ck_exchange_client_capability;

ALTER TABLE exchange_client_capability ADD CONSTRAINT ck_exchange_client_capability CHECK (capability IN (
    'exchange.connect',
    'exchange.blueprints.read',
    'exchange.blueprints.write',
    'exchange.stock.read',
    'exchange.stock.write',
    'exchange.hangar.read',
    'exchange.hangar.write',
    'exchange.demand.read',
    'exchange.demand.details',
    'exchange.orgunits.read',
    'exchange.orgstock.read',
    'exchange.orgstock.details',
    'exchange.orgstock.write',
    'exchange.refinery.read',
    'exchange.refinery.write',
    'exchange.refinery.store',
    'exchange.drafts.blueprints',
    'exchange.drafts.refinery',
    'exchange.bank.read',
    'exchange.bank.request',
    'exchange.bank.queue',
    'exchange.patch.read',
    'exchange.patch.write',
    'exchange.joborders.read',
    'exchange.joborders.write',
    'exchange.catalog.manufacturers.read'));
