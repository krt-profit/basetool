CREATE TABLE quantum_drive_revision (
    backend_slot INTEGER PRIMARY KEY,
    changes BIGINT NOT NULL
);

CREATE FUNCTION mark_quantum_drive_change() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    slot INTEGER;
BEGIN
    IF current_setting('basetool.drive_changed', true) IS DISTINCT FROM 'yes' THEN
        -- A reusable PostgreSQL slot gives each concurrent writer its own counter.
        SELECT backend_id INTO STRICT slot
          FROM pg_stat_get_backend_idset() AS backend_id
         WHERE pg_stat_get_backend_pid(backend_id) = pg_backend_pid();

        INSERT INTO quantum_drive_revision (backend_slot, changes) VALUES (slot, 1)
        ON CONFLICT (backend_slot) DO UPDATE SET changes = quantum_drive_revision.changes + 1;
        PERFORM set_config('basetool.drive_changed', 'yes', true);
    END IF;
    RETURN NULL;
END;
$$;

CREATE TRIGGER ship_type_drive_change
    AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON ship_type
    FOR EACH STATEMENT EXECUTE FUNCTION mark_quantum_drive_change();

CREATE TRIGGER ship_type_loadout_port_drive_change
    AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON ship_type_loadout_port
    FOR EACH STATEMENT EXECUTE FUNCTION mark_quantum_drive_change();

CREATE TRIGGER game_item_drive_change
    AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON game_item
    FOR EACH STATEMENT EXECUTE FUNCTION mark_quantum_drive_change();

CREATE TRIGGER game_item_stat_drive_change
    AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON game_item_stat
    FOR EACH STATEMENT EXECUTE FUNCTION mark_quantum_drive_change();

CREATE TRIGGER game_item_fact_drive_change
    AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON game_item_fact
    FOR EACH STATEMENT EXECUTE FUNCTION mark_quantum_drive_change();
