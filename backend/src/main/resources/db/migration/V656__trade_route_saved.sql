CREATE TABLE trade_route_saved (
    id              UUID                     PRIMARY KEY,
    version         BIGINT                   NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    user_id         UUID                     NOT NULL,
    name            VARCHAR(80)              NOT NULL,
    note            VARCHAR(500),
    label_version   BIGINT                   NOT NULL DEFAULT 0,
    content_version BIGINT                   NOT NULL DEFAULT 0,
    last_opened_at  TIMESTAMP WITH TIME ZONE NOT NULL,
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
    CONSTRAINT fk_trade_route_saved_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_route_saved_name CHECK (btrim(name) <> '')
);

CREATE INDEX idx_trade_route_saved_user_opened ON trade_route_saved (user_id, last_opened_at DESC);

COMMENT ON TABLE trade_route_saved IS
    'A trade route a member keeps (REQ-TRADE-080). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_saved.user_id IS
    'app_user.id of the member. FK ON DELETE CASCADE (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_saved.name IS 'Member free text; not unique.';
COMMENT ON COLUMN trade_route_saved.note IS 'Member free text; NULL without one.';
COMMENT ON COLUMN trade_route_saved.label_version IS 'Counter of name and note (REQ-TRADE-082).';
COMMENT ON COLUMN trade_route_saved.content_version IS
    'Counter of request and stops (REQ-TRADE-082); a refresh of the snapshot leaves it.';
COMMENT ON COLUMN trade_route_saved.last_opened_at IS 'Orders the list; outside both counters.';
COMMENT ON COLUMN trade_route_saved.request IS 'The route request as the member entered it.';
COMMENT ON COLUMN trade_route_saved.ships IS 'What the snapshot counts with for each ship.';
COMMENT ON COLUMN trade_route_saved.route IS 'The snapshot of the route, its leg paths included.';
COMMENT ON COLUMN trade_route_saved.data_version IS 'The data version the snapshot was computed on.';
COMMENT ON COLUMN trade_route_saved.title IS
    'The snapshot''s stop sequence; with the five columns after it a copy for the list.';
