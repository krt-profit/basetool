CREATE TABLE trade_route_unit (
    id                 UUID                     PRIMARY KEY,
    version            BIGINT                   NOT NULL DEFAULT 0,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    owning_org_unit_id UUID                     NOT NULL REFERENCES org_unit (id),
    contributor_id     UUID,
    name               VARCHAR(80)              NOT NULL,
    note               VARCHAR(500),
    label_version      BIGINT                   NOT NULL DEFAULT 0,
    content_version    BIGINT                   NOT NULL DEFAULT 0,
    snapshot_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    request            JSONB                    NOT NULL,
    ships              JSONB                    NOT NULL,
    route              JSONB                    NOT NULL,
    data_version       VARCHAR(255)             NOT NULL,
    title              TEXT                     NOT NULL,
    stop_count         INTEGER                  NOT NULL,
    ship_count         INTEGER                  NOT NULL,
    profit             NUMERIC                  NOT NULL,
    seconds            DOUBLE PRECISION,
    profit_per_hour    NUMERIC,
    CONSTRAINT fk_trade_route_unit_contributor
        FOREIGN KEY (contributor_id) REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT ck_trade_route_unit_name CHECK (btrim(name) <> '')
);

CREATE INDEX idx_trade_route_unit_owner_name ON trade_route_unit (owning_org_unit_id, name);
CREATE INDEX idx_trade_route_unit_contributor ON trade_route_unit (contributor_id);

COMMENT ON TABLE trade_route_unit IS
    'A trade route in an org unit''s list (REQ-TRADE-093). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_unit.owning_org_unit_id IS 'org_unit.id; never changes.';
COMMENT ON COLUMN trade_route_unit.contributor_id IS
    'app_user.id of the member who added it. FK ON DELETE SET NULL (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_unit.name IS 'Member free text; not unique.';
COMMENT ON COLUMN trade_route_unit.note IS 'Member free text the unit reads; NULL without one.';
COMMENT ON COLUMN trade_route_unit.label_version IS 'Counter of name and note (REQ-TRADE-082).';
COMMENT ON COLUMN trade_route_unit.content_version IS
    'Counter of request and stops (REQ-TRADE-082).';
COMMENT ON COLUMN trade_route_unit.snapshot_at IS 'When request and snapshot were stored.';
COMMENT ON COLUMN trade_route_unit.request IS
    'The route request with ship types and without a starting capital.';
COMMENT ON COLUMN trade_route_unit.ships IS 'What the snapshot counts with for each ship.';
COMMENT ON COLUMN trade_route_unit.route IS 'The snapshot of the route, its leg paths included.';
COMMENT ON COLUMN trade_route_unit.data_version IS 'The data version the snapshot was computed on.';
COMMENT ON COLUMN trade_route_unit.title IS
    'The snapshot''s stop sequence; with the five columns after it a copy for the list.';