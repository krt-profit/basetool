-- REQ-LOADOUT-042, ADR-0494: the members an administrator banned from sharing by code. The ban covers
-- every kind of share and goes with the account. Who set it stands in the audit log only.

CREATE TABLE sharing_ban (
    user_id   UUID                     PRIMARY KEY,
    banned_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT fk_sharing_ban_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
);

COMMENT ON TABLE sharing_ban IS
    'The members an administrator banned from sharing by code (REQ-LOADOUT-042).';
