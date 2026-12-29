-- REQ-LXCH-003, REQ-XCH-013: the change feed of the member's loadouts. A write to a private note is
-- logged as LOADOUT_NOTE under the loadout's key, so that only a client that may read the notes sees
-- it. Every write of slots, paint or weapon assignment raises a counter on ship_loadout, whose
-- trigger sequences it.
ALTER TABLE exchange_change DROP CONSTRAINT ck_exchange_change_resource;

ALTER TABLE exchange_change
    ADD CONSTRAINT ck_exchange_change_resource
        CHECK (resource IN ('BLUEPRINT', 'STOCK', 'SHIP', 'ORG_STOCK', 'BANK_REQUEST',
                            'REFINERY_ORDER', 'JOB_ORDER', 'LOANER', 'LOADOUT', 'LOADOUT_NOTE'));

CREATE FUNCTION exchange_loadout_owner(p_loadout UUID)
RETURNS UUID AS $$
    SELECT s.owner_id FROM ship_loadout l JOIN ship s ON s.id = l.ship_id WHERE l.id = p_loadout;
$$ LANGUAGE sql STABLE;

COMMENT ON FUNCTION exchange_loadout_owner(UUID) IS
    'The member whose ship has the loadout, or null once the loadout or its ship is gone (REQ-LXCH-003).';

CREATE FUNCTION exchange_record_ship_loadouts(p_owner UUID, p_ship UUID)
RETURNS VOID AS $$
BEGIN
    PERFORM exchange_record_change(p_owner, 'LOADOUT', l.id::text)
       FROM ship_loadout l
      WHERE l.ship_id = p_ship;
END;
$$ LANGUAGE plpgsql;

COMMENT ON FUNCTION exchange_record_ship_loadouts(UUID, UUID) IS
    'Announces every loadout of a ship to a member in the loadout feed (REQ-LXCH-003).';

CREATE FUNCTION exchange_loadout_changed()
RETURNS TRIGGER AS $$
DECLARE
    v_loadout ship_loadout := CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
BEGIN
    PERFORM exchange_record_change(s.owner_id, 'LOADOUT', v_loadout.id::text)
       FROM ship s
      WHERE s.id = v_loadout.ship_id;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ship_loadout_exchange_change
AFTER INSERT OR UPDATE OR DELETE ON ship_loadout
FOR EACH ROW EXECUTE FUNCTION exchange_loadout_changed();

COMMENT ON TRIGGER trg_ship_loadout_exchange_change ON ship_loadout IS
    'Sequences every write of a loadout under its ship''s owner; a loadout that goes with its ship is sequenced by the ship''s trigger (REQ-LXCH-003).';

-- Runs before the write, while the loadouts a deleted ship takes along can still be read.
CREATE FUNCTION exchange_ship_loadouts_changed()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        PERFORM exchange_record_ship_loadouts(OLD.owner_id, OLD.id);
        RETURN OLD;
    END IF;
    IF NEW.owner_id IS DISTINCT FROM OLD.owner_id THEN
        PERFORM exchange_record_ship_loadouts(OLD.owner_id, OLD.id);
        PERFORM exchange_record_ship_loadouts(NEW.owner_id, NEW.id);
    ELSIF NEW.ship_type_id IS DISTINCT FROM OLD.ship_type_id THEN
        PERFORM exchange_record_ship_loadouts(NEW.owner_id, NEW.id);
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ship_loadouts_exchange_change
BEFORE DELETE OR UPDATE OF owner_id, ship_type_id ON ship
FOR EACH ROW EXECUTE FUNCTION exchange_ship_loadouts_changed();

COMMENT ON TRIGGER trg_ship_loadouts_exchange_change ON ship IS
    'Announces a ship''s loadouts when the ship goes, changes its owner or changes its type (REQ-LXCH-003).';

CREATE FUNCTION exchange_active_loadout_changed()
RETURNS TRIGGER AS $$
DECLARE
    v_ship UUID := CASE WHEN TG_OP = 'DELETE' THEN OLD.ship_id ELSE NEW.ship_id END;
BEGIN
    PERFORM exchange_record_ship_loadouts(s.owner_id, s.id) FROM ship s WHERE s.id = v_ship;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ship_active_loadout_exchange_change
AFTER INSERT OR UPDATE OR DELETE ON ship_active_loadout
FOR EACH ROW EXECUTE FUNCTION exchange_active_loadout_changed();

COMMENT ON TRIGGER trg_ship_active_loadout_exchange_change ON ship_active_loadout IS
    'Announces every loadout of a ship when its active mark changes, since each of them carries the mark''s counter (REQ-LXCH-003).';

CREATE FUNCTION exchange_loadout_note_changed()
RETURNS TRIGGER AS $$
DECLARE
    v_loadout UUID := CASE WHEN TG_OP = 'DELETE' THEN OLD.loadout_id ELSE NEW.loadout_id END;
BEGIN
    PERFORM exchange_record_change(
        exchange_loadout_owner(v_loadout), 'LOADOUT_NOTE', v_loadout::text);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ship_loadout_note_exchange_change
AFTER INSERT OR UPDATE OR DELETE ON ship_loadout_note
FOR EACH ROW EXECUTE FUNCTION exchange_loadout_note_changed();

COMMENT ON TRIGGER trg_ship_loadout_note_exchange_change ON ship_loadout_note IS
    'Sequences every write of a private note as LOADOUT_NOTE under its loadout, without the slot or the text (REQ-LXCH-003, REQ-LXCH-007).';

CREATE FUNCTION exchange_share_code_changed()
RETURNS TRIGGER AS $$
DECLARE
    v_share share_code := CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
BEGIN
    IF v_share.kind = 'LOADOUT' THEN
        PERFORM exchange_record_change(
            exchange_loadout_owner(v_share.target_id), 'LOADOUT', v_share.target_id::text);
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_share_code_exchange_change
AFTER INSERT OR UPDATE OR DELETE ON share_code
FOR EACH ROW EXECUTE FUNCTION exchange_share_code_changed();

COMMENT ON TRIGGER trg_share_code_exchange_change ON share_code IS
    'Announces a loadout when a share of it starts or ends (REQ-LXCH-003).';

-- A status changes without a write to the loadout, so the backend announces those by their ids.
CREATE FUNCTION exchange_record_loadouts(p_loadouts UUID[])
RETURNS INTEGER AS $$
DECLARE
    v_tx    BIGINT := (pg_current_xact_id()::text)::bigint;
    v_count INTEGER;
BEGIN
    INSERT INTO exchange_change
        (user_id, resource, entity_key, source_channel, source_client, source_key,
         source_patch_change)
    SELECT s.owner_id, 'LOADOUT', l.id::text,
           src.channel, src.client, src.installation_key, src.patch_change
      FROM ship_loadout l
      JOIN ship s ON s.id = l.ship_id
      JOIN app_user u ON u.id = s.owner_id
     CROSS JOIN exchange_change_source() src
     WHERE l.id = ANY (p_loadouts)
       AND NOT EXISTS (SELECT 1
                         FROM exchange_change ec
                        WHERE ec.user_id = s.owner_id
                          AND ec.resource = 'LOADOUT'
                          AND ec.entity_key = l.id::text
                          AND ec.tx = v_tx)
     ORDER BY s.owner_id, l.id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    RETURN v_count;
END;
$$ LANGUAGE plpgsql;

COMMENT ON FUNCTION exchange_record_loadouts(UUID[]) IS
    'Announces loadouts to their owners, at most once per loadout and writing transaction, and returns how many it announced (REQ-LXCH-003).';

CREATE FUNCTION exchange_record_ship_type_loadouts(p_ship_type UUID)
RETURNS INTEGER AS $$
    SELECT exchange_record_loadouts(ARRAY(
        SELECT l.id FROM ship_loadout l JOIN ship s ON s.id = l.ship_id
         WHERE s.ship_type_id = p_ship_type));
$$ LANGUAGE sql;

COMMENT ON FUNCTION exchange_record_ship_type_loadouts(UUID) IS
    'Announces every loadout on ships and loaners of a type, at most once per loadout and writing transaction, and returns how many it announced (REQ-LXCH-003).';
