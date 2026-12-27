-- REQ-LXCH-008: which client started a running share; the row goes with the share.
CREATE TABLE exchange_share_origin (
    share_id         UUID PRIMARY KEY REFERENCES share_code (id) ON DELETE CASCADE,
    user_id          UUID                     NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    client_id        VARCHAR(64)              NOT NULL,
    installation_key VARCHAR(64)              NOT NULL,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_exchange_share_origin_user_client ON exchange_share_origin (user_id, client_id);

-- REQ-LXCH-009: the Idempotency-Key a client took a shared loadout over under; the row goes with
-- the copy.
CREATE TABLE exchange_loadout_take_over (
    loadout_id      UUID PRIMARY KEY REFERENCES ship_loadout (id) ON DELETE CASCADE,
    user_id         UUID                     NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    client_id       VARCHAR(64)              NOT NULL,
    idempotency_key VARCHAR(128)             NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_exchange_loadout_take_over_key UNIQUE (user_id, client_id, idempotency_key)
);
