-- REQ-P4K-030, ADR-0449: the metres a projectile of the entry flies before it expires (its speed
-- times its lifetime), written by the P4K import from the weapon projection's
-- nominalFlightDistance. NULL where the catalogue states none.
ALTER TABLE game_item_weapon_mode
    ADD COLUMN flight_distance DOUBLE PRECISION,
    ADD CONSTRAINT chk_game_item_weapon_mode_flight_distance
        CHECK (flight_distance IS NULL OR flight_distance > 0);
