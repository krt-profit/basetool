CREATE TABLE trade_route_stop_overheads (
    user_id                   UUID                     PRIMARY KEY,
    version                   BIGINT                   NOT NULL DEFAULT 0,
    created_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at                TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    station_overhead_minutes  INTEGER,
    outpost_overhead_minutes  INTEGER,
    city_overhead_minutes     INTEGER,
    other_overhead_minutes    INTEGER,
    station_surcharge_minutes INTEGER,
    outpost_surcharge_minutes INTEGER,
    city_surcharge_minutes    INTEGER,
    other_surcharge_minutes   INTEGER,
    CONSTRAINT fk_trade_route_stop_overheads_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_route_stop_overheads_range CHECK (
        station_overhead_minutes BETWEEN 0 AND 120
        AND outpost_overhead_minutes BETWEEN 0 AND 120
        AND city_overhead_minutes BETWEEN 0 AND 120
        AND other_overhead_minutes BETWEEN 0 AND 120
        AND station_surcharge_minutes BETWEEN 0 AND 120
        AND outpost_surcharge_minutes BETWEEN 0 AND 120
        AND city_surcharge_minutes BETWEEN 0 AND 120
        AND other_surcharge_minutes BETWEEN 0 AND 120)
);

COMMENT ON TABLE trade_route_stop_overheads IS
    'A member''s own stop overheads and convoy surcharges per kind of place (REQ-TRADE-027). A missing row and a NULL column both mean the default. Owned by the traderoute module; own optimistic-lock version.';
COMMENT ON COLUMN trade_route_stop_overheads.user_id IS
    'app_user.id of the member. FK ON DELETE CASCADE (REQ-DATA-008).';
