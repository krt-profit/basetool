ALTER TABLE external_sync_run
    DROP CONSTRAINT IF EXISTS ck_external_sync_run_source;
ALTER TABLE external_sync_run
    ADD CONSTRAINT ck_external_sync_run_source
        CHECK (source_system IN ('UEX', 'SCWIKI', 'P4K', 'RSI'));

ALTER TABLE external_sync_report
    DROP CONSTRAINT IF EXISTS chk_external_sync_report_source_system;
ALTER TABLE external_sync_report
    ADD CONSTRAINT chk_external_sync_report_source_system
        CHECK (source_system IN ('UEX', 'SCWIKI', 'P4K', 'RSI'));
