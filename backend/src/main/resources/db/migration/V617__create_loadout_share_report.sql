-- REQ-LOADOUT-041, REQ-LOADOUT-049, REQ-LOADOUT-050: members' reports about shared loadouts. A report
-- outlives its loadout, so loadout_id references nothing. It goes with the reported member; without its
-- reporter it stays while it is open.

CREATE TABLE loadout_share_report (
    id             UUID                     PRIMARY KEY,
    loadout_id     UUID                     NOT NULL,
    reported_name  VARCHAR(60)              NOT NULL,
    ship_type_name VARCHAR(255)             NOT NULL,
    owner_id       UUID                     NOT NULL,
    reporter_id    UUID,
    report_text    VARCHAR(500),
    reported_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    closed_at      TIMESTAMP WITH TIME ZONE,
    outcome        VARCHAR(20),
    CONSTRAINT fk_loadout_share_report_owner
        FOREIGN KEY (owner_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_loadout_share_report_reporter
        FOREIGN KEY (reporter_id) REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT ck_loadout_share_report_outcome CHECK (outcome IN ('CONFIRMED', 'REJECTED')),
    CONSTRAINT ck_loadout_share_report_closed CHECK ((closed_at IS NULL) = (outcome IS NULL))
);

CREATE UNIQUE INDEX uq_loadout_share_report_open
    ON loadout_share_report (loadout_id, reporter_id) WHERE closed_at IS NULL;
CREATE INDEX ix_loadout_share_report_owner ON loadout_share_report (owner_id);
CREATE INDEX ix_loadout_share_report_reporter ON loadout_share_report (reporter_id);
CREATE INDEX ix_loadout_share_report_closed
    ON loadout_share_report (closed_at) WHERE closed_at IS NOT NULL;

COMMENT ON TABLE loadout_share_report IS
    'Reports of members about shared loadouts, open until an administrator closes them (REQ-LOADOUT-041).';
