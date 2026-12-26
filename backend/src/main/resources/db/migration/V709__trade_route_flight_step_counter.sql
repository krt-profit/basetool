ALTER TABLE trade_route_flight
    ADD COLUMN step_counter INTEGER NOT NULL DEFAULT 0;

COMMENT ON COLUMN trade_route_flight.step_counter IS
    'Counter of the steps on and back (REQ-TRADE-138).';
