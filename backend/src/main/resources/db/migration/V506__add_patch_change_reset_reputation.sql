-- REQ-PATCH-019: a patch change may clear the faction standings stored before its live time. The
-- patch changes recorded before the option existed did not clear them.

ALTER TABLE patch_change
    ADD COLUMN reset_reputation BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN patch_change.reset_reputation IS
    'Whether the trigger cleared every faction standing stored before the live time (REQ-PATCH-019).';
