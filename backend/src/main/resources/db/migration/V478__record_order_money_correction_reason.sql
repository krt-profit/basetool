ALTER TABLE job_order_money_operation
    ADD COLUMN correction_reason VARCHAR(1000),
    ADD CONSTRAINT chk_job_order_money_operation_correction_reason
        CHECK (correction_reason IS NULL OR (kind = 'CORRECTION' AND btrim(correction_reason) <> ''));

COMMENT ON COLUMN job_order_money_operation.correction_reason IS
    'The reason the correcting member gave; NULL for every other operation and for a correction the system books (REQ-ORDERS-062).';
