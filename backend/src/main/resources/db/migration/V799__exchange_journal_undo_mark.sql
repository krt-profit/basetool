-- REQ-LXCH-008: an undo's own move of a ship's active mark is no change by somebody else for the next
-- undo, so an entry the undo closed keeps how far it moved the mark's counter.
ALTER TABLE exchange_journal
    ADD COLUMN undo_mark_ship_id UUID,
    ADD COLUMN undo_mark_found   BIGINT,
    ADD COLUMN undo_mark_left    BIGINT,
    ADD CONSTRAINT ck_exchange_journal_undo_mark
        CHECK (num_nulls(undo_mark_ship_id, undo_mark_found, undo_mark_left) = 3
            OR (num_nulls(undo_mark_ship_id, undo_mark_found, undo_mark_left) = 0
                AND undo_mark_left > undo_mark_found));

COMMENT ON COLUMN exchange_journal.undo_mark_ship_id IS
    'The ship whose active mark the undo of this entry moved.';
COMMENT ON COLUMN exchange_journal.undo_mark_found IS
    'The counter of that mark before the first move the undo took back.';
COMMENT ON COLUMN exchange_journal.undo_mark_left IS
    'The counter of that mark after the undo.';
