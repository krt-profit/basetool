ALTER TABLE blueprint_external_alias
    ADD COLUMN submitted_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    ADD COLUMN review_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    ADD CONSTRAINT chk_blueprint_alias_review_status
        CHECK (review_status IN ('PENDING', 'REVIEWED', 'GLOBAL'));

UPDATE blueprint_external_alias SET review_status = 'GLOBAL' WHERE created_by = 'system';

CREATE FUNCTION blueprint_alias_mark_system_seed() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.review_status := 'GLOBAL';
    RETURN NEW;
END;
$$;

CREATE TRIGGER blueprint_alias_system_seed
    BEFORE INSERT ON blueprint_external_alias
    FOR EACH ROW WHEN (NEW.created_by = 'system')
    EXECUTE FUNCTION blueprint_alias_mark_system_seed();

UPDATE blueprint_external_alias a
SET created_by = NULL
WHERE a.review_status = 'PENDING'
  AND NOT EXISTS (SELECT 1 FROM app_user u WHERE u.id::text = a.created_by);

DROP INDEX uq_blueprint_external_alias_source_lower_name;

CREATE UNIQUE INDEX uq_blueprint_external_alias_source_lower_name
    ON blueprint_external_alias (source_system, LOWER(external_name))
    WHERE review_status = 'GLOBAL';

CREATE UNIQUE INDEX uq_blueprint_alias_member_lower_name
    ON blueprint_external_alias (source_system, LOWER(external_name), created_by)
    WHERE review_status <> 'GLOBAL';

CREATE INDEX idx_blueprint_alias_submitter ON blueprint_external_alias (submitted_by);

CREATE INDEX idx_blueprint_alias_pending
    ON blueprint_external_alias (created_at, id) WHERE review_status = 'PENDING';
