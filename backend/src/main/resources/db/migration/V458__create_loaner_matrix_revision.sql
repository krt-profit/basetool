CREATE TABLE loaner_matrix_revision (
    id UUID PRIMARY KEY,
    version BIGINT NOT NULL,
    first_read_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_read_at TIMESTAMP WITH TIME ZONE NOT NULL,
    article_updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    stamp VARCHAR(200),
    etag VARCHAR(256),
    content_hash VARCHAR(64) NOT NULL,
    raw_body TEXT NOT NULL,
    row_count INTEGER NOT NULL,
    CONSTRAINT ck_loaner_matrix_revision_read CHECK (last_read_at >= first_read_at),
    CONSTRAINT ck_loaner_matrix_revision_hash CHECK (content_hash ~ '^[0-9a-f]{64}$'),
    -- 1 MiB, the largest body the read accepts
    CONSTRAINT ck_loaner_matrix_revision_body CHECK (octet_length(raw_body) <= 1048576),
    CONSTRAINT ck_loaner_matrix_revision_rows CHECK (row_count BETWEEN 1 AND 200)
);

CREATE INDEX idx_loaner_matrix_revision_first_read
    ON loaner_matrix_revision (first_read_at DESC);

CREATE TABLE loaner_matrix_row (
    id UUID PRIMARY KEY,
    revision_id UUID NOT NULL REFERENCES loaner_matrix_revision (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    ship_text VARCHAR(200) NOT NULL,
    marked BOOLEAN NOT NULL,
    CONSTRAINT uq_loaner_matrix_row_position UNIQUE (revision_id, position),
    CONSTRAINT ck_loaner_matrix_row_position CHECK (position >= 0)
);

CREATE TABLE loaner_matrix_row_loaner (
    row_id UUID NOT NULL REFERENCES loaner_matrix_row (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    loaner_text VARCHAR(200) NOT NULL,
    PRIMARY KEY (row_id, position),
    CONSTRAINT ck_loaner_matrix_row_loaner_position CHECK (position >= 0)
);
