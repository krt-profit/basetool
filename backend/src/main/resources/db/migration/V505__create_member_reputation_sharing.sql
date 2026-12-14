-- REQ-REP-008: a member's opt-in to show their standings in every org unit's reputation overview.
-- A member without a row has not opted in.

CREATE TABLE member_reputation_sharing (
    user_id        UUID                     PRIMARY KEY,
    version        BIGINT                   NOT NULL DEFAULT 0,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    share_globally BOOLEAN                  NOT NULL,
    CONSTRAINT fk_member_reputation_sharing_user
        FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
);

COMMENT ON TABLE member_reputation_sharing IS
    'Whether a member shows their standings to every org unit (REQ-REP-008); no row means no.';
