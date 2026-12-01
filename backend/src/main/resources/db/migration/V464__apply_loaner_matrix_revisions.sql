-- REQ-HANGAR-031: every time a kept loaner matrix revision was applied; the newest application
-- names the revision in force.
CREATE TABLE loaner_matrix_application (
    id UUID PRIMARY KEY,
    revision_id UUID NOT NULL REFERENCES loaner_matrix_revision (id) ON DELETE CASCADE,
    applied_at TIMESTAMP WITH TIME ZONE NOT NULL,
    mode VARCHAR(16) NOT NULL,
    CONSTRAINT ck_loaner_matrix_application_mode CHECK (mode IN ('AUTOMATIC', 'PAST_THRESHOLD'))
);

CREATE INDEX idx_loaner_matrix_application_applied
    ON loaner_matrix_application (applied_at DESC);

CREATE INDEX idx_loaner_matrix_application_revision
    ON loaner_matrix_application (revision_id);

-- REQ-HANGAR-032: the matrix's share of the concept mark; the backend sets it from the applied
-- revision read through the current mappings, no database trigger writes it.
ALTER TABLE ship_type
    ADD COLUMN loaner_matrix_grants BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN ship_type.loaner_matrix_grants IS
    'Whether a confirmed ship text of a row with loaners of the applied loaner matrix revision maps to the type (REQ-HANGAR-032); a type without a P4K GUID it marks is a concept ship (REQ-P4K-081).';
