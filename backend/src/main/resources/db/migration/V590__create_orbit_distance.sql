-- The fallback distances of REQ-TRADE-010: one row per ordered pair of orbits UEX states a distance
-- for, in whole gigametres, with the star systems the two orbits lie in.
CREATE TABLE orbit_distance (
    id                         UUID PRIMARY KEY,
    version                    BIGINT,
    created_at                 TIMESTAMP WITH TIME ZONE,
    updated_at                 TIMESTAMP WITH TIME ZONE,
    origin_star_system_id      UUID NOT NULL REFERENCES star_system (id) ON DELETE CASCADE,
    origin_orbit_id            UUID NOT NULL REFERENCES orbit (id) ON DELETE CASCADE,
    destination_star_system_id UUID NOT NULL REFERENCES star_system (id) ON DELETE CASCADE,
    destination_orbit_id       UUID NOT NULL REFERENCES orbit (id) ON DELETE CASCADE,
    distance_gm                INTEGER NOT NULL,
    CONSTRAINT uq_orbit_distance_orbits UNIQUE (origin_orbit_id, destination_orbit_id),
    CONSTRAINT ck_orbit_distance_not_negative CHECK (distance_gm >= 0)
);

CREATE INDEX idx_orbit_distance_origin_star_system ON orbit_distance (origin_star_system_id);
CREATE INDEX idx_orbit_distance_destination_star_system
    ON orbit_distance (destination_star_system_id);
CREATE INDEX idx_orbit_distance_destination_orbit ON orbit_distance (destination_orbit_id);
