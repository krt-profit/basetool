-- REQ-P4K-081, REQ-HANGAR-036: a ship type whose concept mark a P4K APPLY moved, kept from the
-- APPLY's commit until a follow-up under the loaner-grants lock settles it; the daily loaner repair
-- run settles what a failed follow-up left.
CREATE TABLE p4k_concept_mark_pending (
    ship_type_id  UUID                     PRIMARY KEY REFERENCES ship_type (id) ON DELETE CASCADE,
    held_p4k_guid BOOLEAN                  NOT NULL,
    run_id        UUID                     NOT NULL,
    noted_at      TIMESTAMP WITH TIME ZONE NOT NULL
);

COMMENT ON TABLE p4k_concept_mark_pending IS
    'Ship types whose concept mark a committed P4K APPLY moved and no settlement has handled yet (REQ-P4K-081).';
COMMENT ON COLUMN p4k_concept_mark_pending.held_p4k_guid IS
    'Whether the type held a P4K GUID before the earliest unsettled APPLY that moved it.';
COMMENT ON COLUMN p4k_concept_mark_pending.run_id IS
    'The p4k_import_run of that APPLY, which the settlement''s audit event names.';
