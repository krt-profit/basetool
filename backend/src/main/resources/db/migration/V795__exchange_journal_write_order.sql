ALTER TABLE exchange_journal ADD COLUMN seq BIGINT GENERATED ALWAYS AS IDENTITY;

COMMENT ON COLUMN exchange_journal.seq IS
    'Order in which the entries were written; the entries of one change set share tx and recorded_at.';
