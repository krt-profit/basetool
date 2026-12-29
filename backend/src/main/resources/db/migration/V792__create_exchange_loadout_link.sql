-- REQ-LXCH-003, REQ-LXCH-006: an installation's own id for a loadout, unique in both directions.
CREATE TABLE exchange_loadout_link (
    id               UUID PRIMARY KEY,
    user_id          UUID                     NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    client_id        VARCHAR(64)              NOT NULL,
    installation_key VARCHAR(64)              NOT NULL,
    external_id      VARCHAR(128)             NOT NULL,
    loadout_id       UUID                     NOT NULL REFERENCES ship_loadout (id) ON DELETE CASCADE,
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uk_exchange_loadout_link_external
        UNIQUE (user_id, client_id, installation_key, external_id),
    CONSTRAINT uk_exchange_loadout_link_loadout
        UNIQUE (user_id, client_id, installation_key, loadout_id)
);

CREATE INDEX idx_exchange_loadout_link_loadout ON exchange_loadout_link (loadout_id);
