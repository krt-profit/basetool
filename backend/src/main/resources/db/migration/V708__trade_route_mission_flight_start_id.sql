ALTER TABLE trade_route_flight
    DROP CONSTRAINT ck_trade_route_flight_start,
    ADD CONSTRAINT ck_trade_route_flight_start CHECK (
        (start_job_id IS NULL) = (start_route_index IS NULL)
        AND (start_job_id IS NOT NULL) = (start_id IS NOT NULL AND mission_route_id IS NULL));

COMMENT ON COLUMN trade_route_flight.start_id IS
    'The id of the request that started it (REQ-TRADE-135, REQ-TRADE-136).';
COMMENT ON COLUMN trade_route_flight.start_job_id IS
    'The route job that request named; NULL for a mission flight. No FK, jobs live in Redis.';

ALTER TABLE trade_route_flight_history
    DROP CONSTRAINT ck_trade_route_flight_history_start_id;

CREATE UNIQUE INDEX uq_trade_route_flight_history_mission_start
    ON trade_route_flight_history (mission_route_id, start_id) WHERE start_id IS NOT NULL;

COMMENT ON COLUMN trade_route_flight_history.start_id IS
    'The start id of the flight; a request that carries it again starts nothing (REQ-TRADE-135, REQ-TRADE-136).';
