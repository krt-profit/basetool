ALTER TABLE trade_route_flight
    ALTER COLUMN user_id DROP NOT NULL,
    ADD COLUMN mission_route_id UUID,
    ADD COLUMN fleet JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD CONSTRAINT fk_trade_route_flight_mission_route
        FOREIGN KEY (mission_route_id) REFERENCES trade_route_mission (id) ON DELETE CASCADE,
    ADD CONSTRAINT uq_trade_route_flight_mission_route UNIQUE (mission_route_id),
    ADD CONSTRAINT ck_trade_route_flight_holder
        CHECK ((user_id IS NULL) <> (mission_route_id IS NULL)),
    DROP CONSTRAINT ck_trade_route_flight_source,
    ADD CONSTRAINT ck_trade_route_flight_source CHECK (
        (source_kind = 'SAVED' AND source_id IS NOT NULL)
        OR (source_kind = 'UNIT' AND source_id IS NOT NULL AND source_name IS NULL)
        OR (source_kind IN ('COMPUTED', 'SHARED', 'MISSION') AND source_id IS NULL AND source_name IS NULL)),
    ADD CONSTRAINT ck_trade_route_flight_mission_source
        CHECK ((source_kind = 'MISSION') = (mission_route_id IS NOT NULL));

COMMENT ON TABLE trade_route_flight IS
    'The one route a member or the fleet of a mission route flies (REQ-TRADE-133, REQ-TRADE-135, REQ-TRADE-136). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_flight.user_id IS
    'app_user.id of the member; NULL for a mission flight. FK ON DELETE CASCADE (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_flight.mission_route_id IS
    'The mission route its fleet flies; NULL for a personal flight.';
COMMENT ON COLUMN trade_route_flight.fleet IS
    'The mission units in the order of the ships, frozen at the start; empty without a fleet.';

ALTER TABLE trade_route_flight_loading
    ADD COLUMN ticked_by UUID,
    ADD CONSTRAINT fk_trade_route_flight_loading_ticked_by
        FOREIGN KEY (ticked_by) REFERENCES app_user (id) ON DELETE SET NULL;

CREATE INDEX idx_trade_route_flight_loading_ticked_by
    ON trade_route_flight_loading (ticked_by) WHERE ticked_by IS NOT NULL;

COMMENT ON COLUMN trade_route_flight_loading.ticked_by IS
    'app_user.id of who ticked the job of a mission flight; NULL in a personal flight and after the account is gone.';

ALTER TABLE trade_route_flight_history
    ALTER COLUMN user_id DROP NOT NULL,
    ADD COLUMN mission_route_id UUID,
    ADD CONSTRAINT fk_trade_route_flight_history_mission_route
        FOREIGN KEY (mission_route_id) REFERENCES trade_route_mission (id) ON DELETE CASCADE,
    ADD CONSTRAINT ck_trade_route_flight_history_holder
        CHECK ((user_id IS NULL) <> (mission_route_id IS NULL)),
    DROP CONSTRAINT ck_trade_route_flight_history_source,
    ADD CONSTRAINT ck_trade_route_flight_history_source
        CHECK (source_kind IN ('COMPUTED', 'SAVED', 'UNIT', 'SHARED', 'MISSION'));

CREATE INDEX idx_trade_route_flight_history_mission_route
    ON trade_route_flight_history (mission_route_id, ended_at DESC)
    WHERE mission_route_id IS NOT NULL;

COMMENT ON TABLE trade_route_flight_history IS
    'A flight a member or a mission''s fleet ended (REQ-TRADE-150, REQ-TRADE-152). Owned by the traderoute module.';
COMMENT ON COLUMN trade_route_flight_history.user_id IS
    'app_user.id of the member; NULL for a mission flight. FK ON DELETE CASCADE (REQ-DATA-008).';
COMMENT ON COLUMN trade_route_flight_history.mission_route_id IS
    'The mission route the flight stays with; NULL for a personal flight.';
