-- REQ-HANGAR-039: a rollback sets the revision that was pending aside, so it no longer waits or
-- applies automatically; an administrator can put it in force like any earlier kept revision.
ALTER TABLE loaner_matrix_revision
    ADD COLUMN set_aside_at TIMESTAMP WITH TIME ZONE;

COMMENT ON COLUMN loaner_matrix_revision.set_aside_at IS
    'When a rollback set this revision aside while it was pending (REQ-HANGAR-039); a revision set aside is never pending again.';
