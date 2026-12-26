-- The system graph of REQ-TRADE-028: one row per directed jump tunnel UEX lists, bound to its two
-- gateway orbits and the star systems they lie in.
CREATE TABLE jump_point_edge (
    id                         UUID PRIMARY KEY,
    version                    BIGINT,
    created_at                 TIMESTAMP WITH TIME ZONE,
    updated_at                 TIMESTAMP WITH TIME ZONE,
    origin_star_system_id      UUID NOT NULL REFERENCES star_system (id) ON DELETE CASCADE,
    origin_orbit_id            UUID NOT NULL REFERENCES orbit (id) ON DELETE CASCADE,
    destination_star_system_id UUID NOT NULL REFERENCES star_system (id) ON DELETE CASCADE,
    destination_orbit_id       UUID NOT NULL REFERENCES orbit (id) ON DELETE CASCADE,
    CONSTRAINT uq_jump_point_edge_orbits UNIQUE (origin_orbit_id, destination_orbit_id),
    CONSTRAINT ck_jump_point_edge_two_orbits CHECK (origin_orbit_id <> destination_orbit_id)
);

CREATE INDEX idx_jump_point_edge_origin_star_system ON jump_point_edge (origin_star_system_id);
CREATE INDEX idx_jump_point_edge_destination_star_system
    ON jump_point_edge (destination_star_system_id);
CREATE INDEX idx_jump_point_edge_destination_orbit ON jump_point_edge (destination_orbit_id);
