CREATE TABLE trade_route_flight (
    id              UUID                     PRIMARY KEY,
    version         BIGINT                   NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    user_id         UUID                     NOT NULL,
    source_kind     VARCHAR(12)              NOT NULL,
    source_id       UUID,
    started_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    last_write_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    last_client     VARCHAR(64),
    position_step   INTEGER                  NOT NULL DEFAULT 0,
    route_counter   BIGINT                   NOT NULL DEFAULT 0,
    edit_cursor     INTEGER                  NOT NULL DEFAULT 0,
    request         JSONB                    NOT NULL,
    ships           JSONB                    NOT NULL,
    route           JSONB                    NOT NULL,
    data_version    VARCHAR(255)             NOT NULL,
    planned_profit  NUMERIC                  NOT NULL,
    CONSTRAINT fk_trade_route_flight_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT uq_trade_route_flight_user UNIQUE (user_id),
    CONSTRAINT ck_trade_route_flight_source CHECK (
        (source_kind = 'SAVED' AND source_id IS NOT NULL)
        OR (source_kind IN ('COMPUTED', 'SHARED') AND source_id IS NULL)),
    CONSTRAINT ck_trade_route_flight_step CHECK (position_step >= 0)
);

CREATE INDEX idx_trade_route_flight_last_write ON trade_route_flight (last_write_at);

COMMENT ON TABLE trade_route_flight IS
    'The one route a member flies (REQ-TRADE-133, REQ-TRADE-135). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_flight.user_id IS
    'app_user.id of the member. FK ON DELETE CASCADE (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_flight.source_id IS
    'The saved route it was started from, for the write-back only; no FK, the route may be deleted.';
COMMENT ON COLUMN trade_route_flight.last_client IS
    'The exchange client behind the last write; NULL for the web.';
COMMENT ON COLUMN trade_route_flight.position_step IS
    'Twice the position of the stop, one more on the leg after it.';
COMMENT ON COLUMN trade_route_flight.route_counter IS
    'Counter of stops, plan and marks (REQ-TRADE-143).';
COMMENT ON COLUMN trade_route_flight.edit_cursor IS
    'Place of the current route among the edit steps since the last tick (REQ-TRADE-147).';
COMMENT ON COLUMN trade_route_flight.ships IS 'What the route counts with, frozen at the start.';
COMMENT ON COLUMN trade_route_flight.route IS 'The whole route with its marks.';
COMMENT ON COLUMN trade_route_flight.planned_profit IS 'The profit planned at the start.';

CREATE TABLE trade_route_flight_loading (
    id             UUID                     PRIMARY KEY,
    version        BIGINT                   NOT NULL DEFAULT 0,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    flight_id      UUID                     NOT NULL,
    stop_index     INTEGER                  NOT NULL,
    ship_index     INTEGER                  NOT NULL,
    commodity_id   UUID                     NOT NULL,
    side           VARCHAR(8)               NOT NULL,
    planned_scu    INTEGER                  NOT NULL,
    planned_price  BIGINT                   NOT NULL,
    actual_scu     INTEGER,
    actual_price   BIGINT,
    CONSTRAINT fk_trade_route_flight_loading_flight
        FOREIGN KEY (flight_id) REFERENCES trade_route_flight (id) ON DELETE CASCADE,
    CONSTRAINT uq_trade_route_flight_loading_trade
        UNIQUE (flight_id, stop_index, ship_index, commodity_id, side),
    CONSTRAINT ck_trade_route_flight_loading_side CHECK (side IN ('PURCHASE', 'SALE')),
    CONSTRAINT ck_trade_route_flight_loading_actual CHECK (
        (actual_scu IS NULL AND actual_price IS NULL)
        OR (actual_scu IS NOT NULL AND actual_scu >= 0
            AND actual_price IS NOT NULL AND actual_price > 0))
);

COMMENT ON TABLE trade_route_flight_loading IS
    'One purchase or sale of one commodity by one ship at one stop of a flight (REQ-TRADE-139). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_flight_loading.commodity_id IS
    'The commodity; no FK, a flight keeps what was traded.';
COMMENT ON COLUMN trade_route_flight_loading.planned_price IS 'Hundredths of an aUEC per SCU.';
COMMENT ON COLUMN trade_route_flight_loading.actual_scu IS 'NULL while the job is not ticked.';
COMMENT ON COLUMN trade_route_flight_loading.actual_price IS 'Hundredths of an aUEC per SCU.';

CREATE TABLE trade_route_flight_plan (
    id             UUID         PRIMARY KEY,
    flight_id      UUID         NOT NULL,
    edit_step      INTEGER,
    loading_id     UUID,
    route_counter  BIGINT       NOT NULL,
    request        JSONB        NOT NULL,
    route          JSONB        NOT NULL,
    data_version   VARCHAR(255) NOT NULL,
    CONSTRAINT fk_trade_route_flight_plan_flight
        FOREIGN KEY (flight_id) REFERENCES trade_route_flight (id) ON DELETE CASCADE,
    CONSTRAINT fk_trade_route_flight_plan_loading
        FOREIGN KEY (loading_id) REFERENCES trade_route_flight_loading (id) ON DELETE CASCADE,
    CONSTRAINT uq_trade_route_flight_plan_step UNIQUE (flight_id, edit_step),
    CONSTRAINT uq_trade_route_flight_plan_loading UNIQUE (loading_id),
    CONSTRAINT ck_trade_route_flight_plan_kind CHECK ((edit_step IS NULL) <> (loading_id IS NULL))
);

COMMENT ON TABLE trade_route_flight_plan IS
    'Another route of a flight: an edit step to undo or redo (REQ-TRADE-147), or the route before a deviating tick (REQ-TRADE-140). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_flight_plan.edit_step IS
    'Its place among the edit steps: below the flight''s edit_cursor to undo, above it to redo.';
COMMENT ON COLUMN trade_route_flight_plan.loading_id IS 'The job whose tick replaced the route.';
COMMENT ON COLUMN trade_route_flight_plan.route_counter IS
    'The flight''s route_counter once the route was replaced.';
