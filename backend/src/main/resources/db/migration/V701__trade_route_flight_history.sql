CREATE TABLE trade_route_flight_history (
    id              UUID                     PRIMARY KEY,
    user_id         UUID                     NOT NULL,
    source_kind     VARCHAR(12)              NOT NULL,
    outcome         VARCHAR(12)              NOT NULL,
    stop_reached    INTEGER                  NOT NULL,
    stop_count      INTEGER                  NOT NULL,
    ship_count      INTEGER                  NOT NULL,
    title           TEXT                     NOT NULL,
    earned_profit   NUMERIC                  NOT NULL,
    planned_profit  NUMERIC                  NOT NULL,
    ended_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    request         JSONB                    NOT NULL,
    ships           JSONB                    NOT NULL,
    route           JSONB                    NOT NULL,
    loading_jobs    JSONB                    NOT NULL,
    data_version    VARCHAR(255)             NOT NULL,
    CONSTRAINT fk_trade_route_flight_history_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_route_flight_history_source
        CHECK (source_kind IN ('COMPUTED', 'SAVED', 'SHARED')),
    CONSTRAINT ck_trade_route_flight_history_outcome
        CHECK (outcome IN ('FINISHED', 'ABANDONED', 'EXPIRED'))
);

CREATE INDEX idx_trade_route_flight_history_user_ended
    ON trade_route_flight_history (user_id, ended_at DESC);
CREATE INDEX idx_trade_route_flight_history_ended ON trade_route_flight_history (ended_at);

COMMENT ON TABLE trade_route_flight_history IS
    'A flight a member ended (REQ-TRADE-150). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_flight_history.user_id IS
    'app_user.id of the member. FK ON DELETE CASCADE (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_flight_history.stop_reached IS
    'The stop the convoy was at or left last, counted from one.';
COMMENT ON COLUMN trade_route_flight_history.route IS
    'The final route without any stop, leg or route time.';
COMMENT ON COLUMN trade_route_flight_history.loading_jobs IS
    'The planned and the actual trades of each ship.';
