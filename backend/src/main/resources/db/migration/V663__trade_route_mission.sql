ALTER TABLE mission ADD COLUMN routes_version BIGINT NOT NULL DEFAULT 0;

COMMENT ON COLUMN mission.routes_version IS
    'Counter of the order of the mission''s trade routes (REQ-TRADE-098).';

CREATE TABLE trade_route_mission (
    id              UUID                     PRIMARY KEY,
    version         BIGINT                   NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    mission_id      UUID                     NOT NULL,
    order_index     INTEGER                  NOT NULL,
    name            VARCHAR(80)              NOT NULL,
    note            VARCHAR(500),
    label_version   BIGINT                   NOT NULL DEFAULT 0,
    content_version BIGINT                   NOT NULL DEFAULT 0,
    snapshot_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    fleet           JSONB                    NOT NULL,
    request         JSONB                    NOT NULL,
    ships           JSONB                    NOT NULL,
    route           JSONB                    NOT NULL,
    data_version    VARCHAR(255)             NOT NULL,
    title           TEXT                     NOT NULL,
    stop_count      INTEGER                  NOT NULL,
    ship_count      INTEGER                  NOT NULL,
    profit          NUMERIC                  NOT NULL,
    seconds         DOUBLE PRECISION,
    profit_per_hour NUMERIC,
    CONSTRAINT fk_trade_route_mission_mission
        FOREIGN KEY (mission_id) REFERENCES mission (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_route_mission_name CHECK (btrim(name) <> ''),
    CONSTRAINT ck_trade_route_mission_order CHECK (order_index >= 0)
);

CREATE INDEX idx_trade_route_mission_mission_order
    ON trade_route_mission (mission_id, order_index);

COMMENT ON TABLE trade_route_mission IS
    'A trade route of a mission (REQ-TRADE-097). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_mission.mission_id IS
    'mission.id; never changes. FK ON DELETE CASCADE.';
COMMENT ON COLUMN trade_route_mission.order_index IS
    'Place in the mission''s order from 0; mission.routes_version counts its changes.';
COMMENT ON COLUMN trade_route_mission.name IS 'Mission manager''s free text; not unique.';
COMMENT ON COLUMN trade_route_mission.note IS
    'Mission manager''s free text every reader of the mission sees; NULL without one.';
COMMENT ON COLUMN trade_route_mission.label_version IS 'Counter of name and note.';
COMMENT ON COLUMN trade_route_mission.content_version IS
    'Counter of fleet, request and stored plan.';
COMMENT ON COLUMN trade_route_mission.snapshot_at IS 'When the plan was stored.';
COMMENT ON COLUMN trade_route_mission.fleet IS
    'The mission units the plan was stored for, in the order of its ships; empty without a fleet.';
COMMENT ON COLUMN trade_route_mission.request IS
    'The route request with ship types and its stop times.';
COMMENT ON COLUMN trade_route_mission.ships IS 'What the plan counts with for each ship.';
COMMENT ON COLUMN trade_route_mission.route IS 'The stored plan, its leg paths included.';
COMMENT ON COLUMN trade_route_mission.data_version IS
    'The data version the plan was computed on.';
COMMENT ON COLUMN trade_route_mission.title IS
    'The plan''s stop sequence; with the five columns after it a copy for the list.';
