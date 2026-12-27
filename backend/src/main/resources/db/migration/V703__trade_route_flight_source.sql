ALTER TABLE trade_route_flight
    ADD COLUMN source_name VARCHAR(80),
    DROP CONSTRAINT ck_trade_route_flight_source,
    ADD CONSTRAINT ck_trade_route_flight_source CHECK (
        (source_kind = 'SAVED' AND source_id IS NOT NULL)
        OR (source_kind = 'UNIT' AND source_id IS NOT NULL AND source_name IS NULL)
        OR (source_kind IN ('COMPUTED', 'SHARED') AND source_id IS NULL AND source_name IS NULL));

COMMENT ON COLUMN trade_route_flight.source_id IS
    'The saved or unit route it was started from, for the write-back only; no FK, the route may be deleted.';
COMMENT ON COLUMN trade_route_flight.source_name IS
    'Free text: what the member''s own saved route was called at the start; NULL for any other source.';

ALTER TABLE trade_route_flight_history
    DROP CONSTRAINT ck_trade_route_flight_history_source,
    ADD CONSTRAINT ck_trade_route_flight_history_source
        CHECK (source_kind IN ('COMPUTED', 'SAVED', 'UNIT', 'SHARED'));
