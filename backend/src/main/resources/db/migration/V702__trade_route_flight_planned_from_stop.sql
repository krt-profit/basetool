ALTER TABLE trade_route_flight
    ADD COLUMN planned_from_stop INTEGER NOT NULL DEFAULT 0;
ALTER TABLE trade_route_flight_plan
    ADD COLUMN planned_from_stop INTEGER NOT NULL DEFAULT 0;

COMMENT ON COLUMN trade_route_flight.planned_from_stop IS
    'The first stop whose trades the route plans; before it the route holds only what was done.';
COMMENT ON COLUMN trade_route_flight_plan.planned_from_stop IS
    'The first stop whose trades the route plans; before it the route holds only what was done.';
