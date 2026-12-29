-- REQ-LXCH-003: what a catalogue change judged, noted in its own transaction, so that loadouts saved
-- while it was open are compared again after its commit. The row goes with the feed entries it leads to.
CREATE TABLE loadout_status_recheck (
    id       UUID PRIMARY KEY,
    judged   TEXT                     NOT NULL,
    noted_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_loadout_status_recheck_noted ON loadout_status_recheck (noted_at);

COMMENT ON TABLE loadout_status_recheck IS
    'Catalogue changes whose loadouts must be compared once more after the commit (REQ-LXCH-003).';
COMMENT ON COLUMN loadout_status_recheck.judged IS
    'JSON: the equipment counter each loadout was judged at, and the items the change concerned, if not all.';
