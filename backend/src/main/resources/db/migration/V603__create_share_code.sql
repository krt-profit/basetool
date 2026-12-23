-- REQ-TRADE-088, REQ-LOADOUT-040: the share codes of routes and loadouts alike. issued_share_code
-- remembers every code ever handed out, without a person or a target, so that an ended code never
-- comes back; share_code holds the running shares. The code is stored as it is because the owner's
-- pages show it. The target has no foreign key: the module sharing knows it by kind and id only.

CREATE TABLE issued_share_code (
    code VARCHAR(10) PRIMARY KEY,
    CONSTRAINT ck_issued_share_code_code CHECK (code ~ '^[0-9A-HJKMNP-TV-Z]{10}$')
);

CREATE TABLE share_code (
    id         UUID                     PRIMARY KEY,
    code       VARCHAR(10)              NOT NULL,
    kind       VARCHAR(20)              NOT NULL,
    target_id  UUID                     NOT NULL,
    owner_id   UUID                     NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_share_code_code UNIQUE (code),
    CONSTRAINT uq_share_code_target UNIQUE (kind, target_id),
    CONSTRAINT ck_share_code_kind CHECK (kind IN ('LOADOUT', 'ROUTE')),
    CONSTRAINT fk_share_code_issued FOREIGN KEY (code) REFERENCES issued_share_code (code),
    CONSTRAINT fk_share_code_owner FOREIGN KEY (owner_id) REFERENCES app_user (id) ON DELETE CASCADE
);

CREATE INDEX idx_share_code_owner_id ON share_code (owner_id);

COMMENT ON TABLE issued_share_code IS
    'Every share code ever handed out, so that an ended one is never used again (REQ-LOADOUT-040).';
COMMENT ON TABLE share_code IS
    'The running shares: one code per shared route or loadout; ending a share deletes its row (REQ-TRADE-088).';
COMMENT ON COLUMN share_code.target_id IS
    'The id of the shared route or loadout in the module of its kind.';
