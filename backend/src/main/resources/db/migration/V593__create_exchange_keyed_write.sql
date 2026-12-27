CREATE TABLE exchange_keyed_write (
    id              UUID PRIMARY KEY,
    user_id         UUID                     NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    client_id       VARCHAR(64)              NOT NULL,
    idempotency_key VARCHAR(128)             NOT NULL,
    content_hash    VARCHAR(64)              NOT NULL,
    result          TEXT                     NOT NULL,
    recorded_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uk_exchange_keyed_write_key UNIQUE (user_id, client_id, idempotency_key)
);

CREATE INDEX idx_exchange_keyed_write_recorded_at ON exchange_keyed_write (recorded_at);

COMMENT ON TABLE exchange_keyed_write IS
    'The idempotency key of a client write that adds something without a natural key, with a hash of its content and the result a repeat gets (REQ-XCH-045).';
