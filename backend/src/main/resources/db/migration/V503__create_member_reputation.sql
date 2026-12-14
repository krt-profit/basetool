-- REQ-REP-002: the standing a member holds in one reputation scope of one faction, one row per
-- member, faction and scope with its own version. The catalogue rows are never deleted, only
-- stamped, so the references to them cascade only for completeness.

CREATE TABLE member_reputation (
    id                    UUID                     PRIMARY KEY,
    user_id               UUID                     NOT NULL,
    faction_reputation_id UUID                     NOT NULL,
    scope_id              UUID                     NOT NULL,
    standing_id           UUID                     NOT NULL,
    version               BIGINT                   NOT NULL DEFAULT 0,
    created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT fk_member_reputation_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_member_reputation_faction
        FOREIGN KEY (faction_reputation_id) REFERENCES faction_reputation (id) ON DELETE CASCADE,
    CONSTRAINT fk_member_reputation_scope
        FOREIGN KEY (scope_id) REFERENCES reputation_scope (id) ON DELETE CASCADE,
    CONSTRAINT fk_member_reputation_standing
        FOREIGN KEY (standing_id) REFERENCES reputation_standing (id) ON DELETE CASCADE,
    CONSTRAINT uq_member_reputation_scope UNIQUE (user_id, faction_reputation_id, scope_id)
);

CREATE INDEX idx_member_reputation_faction ON member_reputation (faction_reputation_id);
CREATE INDEX idx_member_reputation_scope ON member_reputation (scope_id);
CREATE INDEX idx_member_reputation_standing ON member_reputation (standing_id);

COMMENT ON TABLE member_reputation IS
    'The standing a member recorded per faction and reputation scope (REQ-REP-002).';
COMMENT ON COLUMN member_reputation.updated_at IS
    'When the member or an admin last changed the standing; shown beside it.';
