ALTER TABLE trade_route_stop_rating
    ADD COLUMN counted_rating SMALLINT,
    ADD COLUMN counted_at     TIMESTAMP WITH TIME ZONE,
    ADD CONSTRAINT ck_trade_route_stop_rating_counted CHECK (
        (counted_rating IS NULL) = (counted_at IS NULL)),
    ADD CONSTRAINT ck_trade_route_stop_rating_counted_value CHECK (
        CASE WHEN scale = 'AVAILABILITY' THEN counted_rating IN (0, 50, 100)
             ELSE counted_rating BETWEEN 1 AND 5 END);

COMMENT ON COLUMN trade_route_stop_rating.counted_rating IS
    'The replaced value of the same day that counted at the last full hour; it counts until the report itself does (REQ-TRADE-127).';
COMMENT ON COLUMN trade_route_stop_rating.counted_at IS
    'When the replaced value was reported.';
