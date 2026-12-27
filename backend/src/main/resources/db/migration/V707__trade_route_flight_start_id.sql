ALTER TABLE trade_route_flight
    ADD COLUMN start_id UUID,
    ADD COLUMN start_job_id UUID,
    ADD COLUMN start_route_index INTEGER,
    ADD CONSTRAINT ck_trade_route_flight_start CHECK (
        num_nonnulls(start_id, start_job_id, start_route_index) = 0
        OR (num_nonnulls(start_id, start_job_id, start_route_index) = 3
            AND mission_route_id IS NULL));

COMMENT ON COLUMN trade_route_flight.start_id IS
    'The id of the request that started a member''s own flight (REQ-TRADE-135); NULL for a mission flight.';
COMMENT ON COLUMN trade_route_flight.start_job_id IS
    'The route job that request named; no FK, jobs live in Redis.';
COMMENT ON COLUMN trade_route_flight.start_route_index IS
    'The place of the started route in the result of that job, counted from zero.';

ALTER TABLE trade_route_flight_history
    ADD COLUMN start_id UUID,
    ADD CONSTRAINT ck_trade_route_flight_history_start_id
        CHECK (start_id IS NULL OR mission_route_id IS NULL);

CREATE UNIQUE INDEX uq_trade_route_flight_history_start
    ON trade_route_flight_history (user_id, start_id) WHERE start_id IS NOT NULL;

COMMENT ON COLUMN trade_route_flight_history.start_id IS
    'The start id of the flight; a request that carries it again starts nothing (REQ-TRADE-135).';
