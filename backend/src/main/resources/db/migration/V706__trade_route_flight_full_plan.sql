ALTER TABLE trade_route_flight
    ADD COLUMN full_plan JSONB;
ALTER TABLE trade_route_flight_plan
    ADD COLUMN full_plan JSONB;

COMMENT ON COLUMN trade_route_flight.full_plan IS
    'The cargo of the last full plan, ids and SCU only, when the route was cut from it (REQ-TRADE-057); NULL when the route is that plan.';
COMMENT ON COLUMN trade_route_flight_plan.full_plan IS
    'As trade_route_flight.full_plan, for the route this row keeps.';
