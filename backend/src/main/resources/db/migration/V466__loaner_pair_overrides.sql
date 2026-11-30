-- REQ-HANGAR-038: an administrator's override of one pair "granting type -> loaner type", keyed on
-- ship types; AUTOMATIC keeps the row as the pair's own optimistic counter.
CREATE TABLE loaner_pair_override (
    id UUID PRIMARY KEY,
    version BIGINT NOT NULL,
    ship_type_id UUID NOT NULL REFERENCES ship_type (id),
    loaner_type_id UUID NOT NULL REFERENCES ship_type (id),
    setting VARCHAR(16) NOT NULL,
    CONSTRAINT uq_loaner_pair_override UNIQUE (ship_type_id, loaner_type_id),
    CONSTRAINT ck_loaner_pair_override_types CHECK (ship_type_id <> loaner_type_id),
    CONSTRAINT ck_loaner_pair_override_setting
        CHECK (setting IN ('AUTOMATIC', 'GRANT', 'DO_NOT_GRANT'))
);

CREATE INDEX idx_loaner_pair_override_loaner_type
    ON loaner_pair_override (loaner_type_id);

-- REQ-HANGAR-039: an administrator applies an earlier kept revision again.
ALTER TABLE loaner_matrix_application
    DROP CONSTRAINT ck_loaner_matrix_application_mode;

ALTER TABLE loaner_matrix_application
    ADD CONSTRAINT ck_loaner_matrix_application_mode
        CHECK (mode IN ('AUTOMATIC', 'PAST_THRESHOLD', 'ROLLBACK'));
