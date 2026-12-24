CREATE TABLE trade_route_shared (
    id              UUID                     PRIMARY KEY,
    version         BIGINT                   NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    user_id         UUID                     NOT NULL,
    name            VARCHAR(80)              NOT NULL,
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
    CONSTRAINT fk_trade_route_shared_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_route_shared_name CHECK (btrim(name) <> '')
);

CREATE INDEX idx_trade_route_shared_user_created ON trade_route_shared (user_id, created_at DESC);

COMMENT ON TABLE trade_route_shared IS
    'A frozen copy of a trade route behind a share code (REQ-TRADE-087). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_shared.user_id IS
    'app_user.id of the member who shares it. FK ON DELETE CASCADE (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_shared.name IS 'Member free text; recipients see it.';
COMMENT ON COLUMN trade_route_shared.request IS
    'The route request; every ship is a type with explicit values, never a hangar ship.';
COMMENT ON COLUMN trade_route_shared.ships IS 'What the snapshot counts with for each ship.';
COMMENT ON COLUMN trade_route_shared.route IS 'The snapshot of the route, its leg paths included.';
COMMENT ON COLUMN trade_route_shared.title IS
    'The snapshot''s stop sequence; with the five columns after it a copy for the list.';
