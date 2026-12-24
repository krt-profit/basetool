-- REQ-LXCH-003: an import changes how loadouts stand without writing them, so the backend announces
-- those whose status changed by their ids.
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

CREATE OR REPLACE FUNCTION exchange_record_ship_type_loadouts(p_ship_type UUID)
RETURNS INTEGER AS $$
    SELECT exchange_record_loadouts(ARRAY(
        SELECT l.id FROM ship_loadout l JOIN ship s ON s.id = l.ship_id
         WHERE s.ship_type_id = p_ship_type));
$$ LANGUAGE sql;
