-- The catalogue domains blueprints (REQ-CATX-018), commodities (REQ-CATX-019) and blueprint-pools
-- (REQ-CATX-020) and the read capabilities of the first two (REQ-CATX-001).

ALTER TABLE exchange_catalog_version DROP CONSTRAINT ck_exchange_catalog_version_domain;

ALTER TABLE exchange_catalog_version ADD CONSTRAINT ck_exchange_catalog_version_domain
    CHECK (domain IN ('MANUFACTURERS', 'ITEMS', 'BLUEPRINTS', 'COMMODITIES', 'BLUEPRINT_POOLS'));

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
    'exchange.catalog.manufacturers.read',
    'exchange.catalog.items.read',
    'exchange.catalog.blueprints.read',
    'exchange.catalog.commodities.read'));
