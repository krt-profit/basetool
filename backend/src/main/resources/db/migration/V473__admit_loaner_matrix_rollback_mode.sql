-- REQ-HANGAR-039: an administrator applies an earlier kept revision again.
ALTER TABLE loaner_matrix_application
    DROP CONSTRAINT IF EXISTS ck_loaner_matrix_application_mode;

ALTER TABLE loaner_matrix_application
    ADD CONSTRAINT ck_loaner_matrix_application_mode
        CHECK (mode IN ('AUTOMATIC', 'PAST_THRESHOLD', 'ROLLBACK'));
