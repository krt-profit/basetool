ALTER TABLE p4k_import_job
    ADD COLUMN failure_reason VARCHAR(32);

ALTER TABLE p4k_import_job
    ADD CONSTRAINT ck_p4k_import_job_failure_reason
        CHECK (failure_reason IN ('INTERRUPTED', 'CATALOGUE_LOCKED', 'OLDER_BUILD', 'SAME_BUILD',
                                  'UNREADABLE', 'TOO_LARGE', 'UNSUPPORTED'));
