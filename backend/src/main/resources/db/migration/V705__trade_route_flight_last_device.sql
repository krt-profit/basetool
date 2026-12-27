ALTER TABLE trade_route_flight
    ADD COLUMN last_device VARCHAR(8),
    ADD CONSTRAINT ck_trade_route_flight_last_device CHECK (
        last_device IS NULL
        OR (last_device IN ('PHONE', 'DESKTOP') AND last_client IS NULL AND mission_route_id IS NULL));

COMMENT ON COLUMN trade_route_flight.last_device IS
    'The kind of device a page named with the last write to a member''s own flight (REQ-TRADE-158); NULL without one, for an exchange client and for a mission flight.';
