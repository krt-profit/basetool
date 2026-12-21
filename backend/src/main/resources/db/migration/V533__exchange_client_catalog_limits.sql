-- A registry client's own catalogue limits (REQ-CATX-014, REQ-XCH-023); NULL keeps the gateway default.

ALTER TABLE exchange_client
    ADD COLUMN catalog_member_requests_per_minute INTEGER,
    ADD COLUMN catalog_client_requests_per_minute INTEGER,
    ADD COLUMN catalog_transfers_per_day          INTEGER;

ALTER TABLE exchange_client
    ADD CONSTRAINT ck_exchange_client_catalog_member_requests_per_minute CHECK (
        catalog_member_requests_per_minute IS NULL
        OR catalog_member_requests_per_minute BETWEEN 1 AND 600),
    ADD CONSTRAINT ck_exchange_client_catalog_client_requests_per_minute CHECK (
        catalog_client_requests_per_minute IS NULL
        OR catalog_client_requests_per_minute BETWEEN 1 AND 6000),
    ADD CONSTRAINT ck_exchange_client_catalog_transfers_per_day CHECK (
        catalog_transfers_per_day IS NULL
        OR catalog_transfers_per_day BETWEEN 1 AND 100);

COMMENT ON COLUMN exchange_client.catalog_member_requests_per_minute IS
    'Catalogue requests per minute per member of this client, overriding the gateway default of 60, or NULL.';
COMMENT ON COLUMN exchange_client.catalog_client_requests_per_minute IS
    'Catalogue requests per minute over all members of this client, overriding the gateway default of 600, or NULL.';
COMMENT ON COLUMN exchange_client.catalog_transfers_per_day IS
    'Catalogue transfers per UTC day per member and domain, overriding the gateway default of 10, or NULL.';
