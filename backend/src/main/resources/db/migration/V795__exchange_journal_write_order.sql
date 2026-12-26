-- REQ-LXCH-008: the stored entries are numbered in the order the undo walked them so far.
ALTER TABLE exchange_journal ADD COLUMN seq BIGINT;

UPDATE exchange_journal j
   SET seq = walked.place
  FROM (SELECT id, row_number() OVER (ORDER BY tx, recorded_at, id) AS place
          FROM exchange_journal) walked
 WHERE walked.id = j.id;

ALTER TABLE exchange_journal ALTER COLUMN seq SET NOT NULL;
ALTER TABLE exchange_journal ALTER COLUMN seq ADD GENERATED ALWAYS AS IDENTITY;

SELECT setval(pg_get_serial_sequence('exchange_journal', 'seq'), COALESCE(MAX(seq), 0) + 1, FALSE)
  FROM exchange_journal;

COMMENT ON COLUMN exchange_journal.seq IS
    'Order in which the entries were written; the entries of one change set share tx and recorded_at.';
