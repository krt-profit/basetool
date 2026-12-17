-- REQ-P4K-105: the values of each mining laser item, from the reduced catalogue's
-- configurations.miningLasers; written by the P4K import only. The throttle minimum is a share of
-- full power, every other value a change in percent; NULL where the catalogue states none.
CREATE TABLE game_item_mining_laser (
    game_item_id             UUID NOT NULL PRIMARY KEY REFERENCES game_item (id) ON DELETE CASCADE,
    throttle_minimum         DOUBLE PRECISION,
    instability              DOUBLE PRECISION,
    optimal_window_size      DOUBLE PRECISION,
    optimal_window_rate      DOUBLE PRECISION,
    resistance               DOUBLE PRECISION,
    shatter_damage           DOUBLE PRECISION,
    cluster_factor           DOUBLE PRECISION,
    catastrophic_window_rate DOUBLE PRECISION,
    inert_filter             DOUBLE PRECISION,
    p4k_value_origin         VARCHAR(16),
    CONSTRAINT ck_game_item_mining_laser_throttle_minimum
        CHECK (throttle_minimum BETWEEN 0 AND 1),
    CONSTRAINT ck_game_item_mining_laser_states_value
        CHECK (num_nonnulls(throttle_minimum, instability, optimal_window_size, optimal_window_rate,
                            resistance, shatter_damage, cluster_factor, catastrophic_window_rate,
                            inert_filter) > 0),
    CONSTRAINT ck_game_item_mining_laser_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'))
);
