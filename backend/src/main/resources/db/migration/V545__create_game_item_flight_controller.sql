-- REQ-P4K-119: the speed and rotation limits of each flight controller item, from the reduced
-- catalogue's configurations.ifcs; written by the P4K import only. NULL is a limit the catalogue does
-- not state.
CREATE TABLE game_item_flight_controller (
    game_item_id         UUID NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    scm_speed            DOUBLE PRECISION,
    max_speed            DOUBLE PRECISION,
    boost_speed_forward  DOUBLE PRECISION,
    boost_speed_backward DOUBLE PRECISION,
    angular_velocity_x   DOUBLE PRECISION,
    angular_velocity_y   DOUBLE PRECISION,
    angular_velocity_z   DOUBLE PRECISION,
    p4k_value_origin     VARCHAR(16) NOT NULL,
    CONSTRAINT ck_game_item_flight_controller_values
        CHECK (num_nonnulls(scm_speed, max_speed, boost_speed_forward, boost_speed_backward,
                            angular_velocity_x, angular_velocity_y, angular_velocity_z) > 0),
    CONSTRAINT ck_game_item_flight_controller_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);
