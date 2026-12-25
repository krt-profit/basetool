-- REQ-LCALC-009 to REQ-LCALC-011: members' reports about values of the loadout calculator and the marks
-- three agreeing ones set. ship_type_id references nothing, so a report outlives a merge of types.

CREATE TABLE loadout_value_report (
    id              UUID                     PRIMARY KEY,
    ship_type_id    UUID                     NOT NULL,
    ship_type_name  VARCHAR(255)             NOT NULL,
    value_kind      VARCHAR(30)              NOT NULL,
    build_version   VARCHAR(100)             NOT NULL,
    formula_version INTEGER                  NOT NULL,
    calculated      DOUBLE PRECISION         NOT NULL,
    shown           DOUBLE PRECISION         NOT NULL,
    setup           JSONB                    NOT NULL,
    report_text     VARCHAR(500),
    reporter_id     UUID                     NOT NULL,
    reported_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    closed_at       TIMESTAMP WITH TIME ZONE,
    outcome         VARCHAR(20),
    CONSTRAINT fk_loadout_value_report_reporter
        FOREIGN KEY (reporter_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_loadout_value_report_outcome CHECK (outcome IN ('CONFIRMED', 'REJECTED')),
    CONSTRAINT ck_loadout_value_report_closed CHECK ((closed_at IS NULL) = (outcome IS NULL))
);

CREATE INDEX ix_loadout_value_report_value
    ON loadout_value_report (ship_type_id, value_kind, build_version, formula_version);
CREATE INDEX ix_loadout_value_report_reporter ON loadout_value_report (reporter_id);
CREATE INDEX ix_loadout_value_report_closed
    ON loadout_value_report (closed_at) WHERE closed_at IS NOT NULL;

CREATE TABLE loadout_disputed_value (
    ship_type_id    UUID                     NOT NULL,
    value_kind      VARCHAR(30)              NOT NULL,
    build_version   VARCHAR(100)             NOT NULL,
    formula_version INTEGER                  NOT NULL,
    marked_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_loadout_disputed_value PRIMARY KEY (ship_type_id, value_kind)
);

COMMENT ON TABLE loadout_value_report IS
    'Reports of members that the game shows another value than the calculator (REQ-LCALC-009).';
COMMENT ON TABLE loadout_disputed_value IS
    'Values three members reported off in the same direction, for one Build and formula version (REQ-LCALC-011).';
