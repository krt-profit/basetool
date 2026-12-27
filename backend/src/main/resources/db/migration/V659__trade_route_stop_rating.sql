CREATE TABLE trade_route_stop_rating (
    id           UUID                     PRIMARY KEY,
    user_id      UUID                     NOT NULL,
    scale        VARCHAR(12)              NOT NULL,
    place_id     UUID,
    terminal_id  UUID,
    commodity_id UUID,
    side         VARCHAR(8),
    rating       SMALLINT                 NOT NULL,
    reported_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    report_day   DATE                     NOT NULL,
    origin       VARCHAR(64)              NOT NULL,
    rated_object TEXT                     NOT NULL GENERATED ALWAYS AS (
        scale || ':' || coalesce(place_id::text, '') || ':' || coalesce(terminal_id::text, '')
            || ':' || coalesce(commodity_id::text, '') || ':' || coalesce(side, '')) STORED,
    CONSTRAINT fk_trade_route_stop_rating_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_trade_route_stop_rating_place
        FOREIGN KEY (place_id) REFERENCES starmap_object (id) ON DELETE CASCADE,
    CONSTRAINT fk_trade_route_stop_rating_terminal
        FOREIGN KEY (terminal_id) REFERENCES terminal (id) ON DELETE CASCADE,
    CONSTRAINT fk_trade_route_stop_rating_commodity
        FOREIGN KEY (commodity_id) REFERENCES material (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_route_stop_rating_scale CHECK (
        (scale = 'DANGER' AND rating BETWEEN 1 AND 5
            AND place_id IS NOT NULL AND terminal_id IS NULL AND commodity_id IS NULL
            AND side IS NULL)
        OR (scale = 'BUGS' AND rating BETWEEN 1 AND 5
            AND place_id IS NULL AND terminal_id IS NOT NULL AND commodity_id IS NULL
            AND side IS NULL)
        OR (scale = 'AVAILABILITY' AND rating IN (0, 50, 100)
            AND place_id IS NULL AND terminal_id IS NOT NULL AND commodity_id IS NOT NULL
            AND side IS NOT NULL AND side IN ('PURCHASE', 'SALE'))),
    CONSTRAINT uq_trade_route_stop_rating_day UNIQUE (user_id, rated_object, report_day)
);

CREATE INDEX idx_trade_route_stop_rating_place ON trade_route_stop_rating (place_id);
CREATE INDEX idx_trade_route_stop_rating_terminal ON trade_route_stop_rating (terminal_id);
CREATE INDEX idx_trade_route_stop_rating_commodity ON trade_route_stop_rating (commodity_id);

COMMENT ON TABLE trade_route_stop_rating IS
    'One member''s report about a stop, one per object and UTC day (REQ-TRADE-117). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_stop_rating.user_id IS
    'app_user.id of the reporting member; no read shows it. FK ON DELETE CASCADE (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_stop_rating.rating IS
    'DANGER and BUGS: 1 to 5; AVAILABILITY: 100 as shown or more, 50 less, 0 nothing there.';
COMMENT ON COLUMN trade_route_stop_rating.origin IS
    'web, app or the id of the exchange client; no surface shows it.';
COMMENT ON COLUMN trade_route_stop_rating.rated_object IS
    'The object as one value without NULL, for the unique constraint.';
