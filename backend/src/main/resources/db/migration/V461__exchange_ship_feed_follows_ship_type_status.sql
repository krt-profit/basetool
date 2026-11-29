-- REQ-XCH-017: a concept mark re-announces a type's ships through the exchange's
-- ShipTypeStatusObserver, a P4K GUID arriving or leaving through the trigger below.

-- Skips a ship the writing transaction already announced, so the observer and the trigger firing
-- in one transaction announce each ship once.
CREATE OR REPLACE FUNCTION exchange_record_ship_type_ships(p_ship_type UUID)
RETURNS INTEGER AS $$
DECLARE
    v_tx    BIGINT := (pg_current_xact_id()::text)::bigint;
    v_count INTEGER;
BEGIN
    INSERT INTO exchange_change
        (user_id, resource, entity_key, source_channel, source_client, source_key,
         source_patch_change)
    SELECT s.owner_id, 'SHIP', s.id::text,
           src.channel, src.client, src.installation_key, src.patch_change
      FROM ship s
      JOIN app_user u ON u.id = s.owner_id
     CROSS JOIN exchange_change_source() src
     WHERE s.ship_type_id = p_ship_type
       AND NOT EXISTS (SELECT 1
                         FROM exchange_change ec
                        WHERE ec.user_id = s.owner_id
                          AND ec.resource = 'SHIP'
                          AND ec.entity_key = s.id::text
                          AND ec.tx = v_tx)
     ORDER BY s.owner_id, s.id;
    GET DIAGNOSTICS v_count = ROW_COUNT;
    RETURN v_count;
END;
$$ LANGUAGE plpgsql;

COMMENT ON FUNCTION exchange_record_ship_type_ships(UUID) IS
    'Re-announces every ship of a ship type in the exchange ship feed, at most once per ship and writing transaction, and returns how many it announced (REQ-XCH-017).';

CREATE OR REPLACE FUNCTION exchange_ship_type_changed()
RETURNS TRIGGER AS $$
BEGIN
    PERFORM exchange_record_ship_type_ships(NEW.id);
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE TRIGGER trg_ship_type_exchange_change
AFTER UPDATE OF p4k_uuid ON ship_type
FOR EACH ROW
WHEN ((NEW.p4k_uuid IS NULL) IS DISTINCT FROM (OLD.p4k_uuid IS NULL))
EXECUTE FUNCTION exchange_ship_type_changed();

COMMENT ON TRIGGER trg_ship_type_exchange_change ON ship_type IS
    'Re-announces every ship of a ship type in the exchange ship feed when the type gains or loses its P4K GUID, which moves its typeStatus between NOT_IN_GAME and FLIGHT_READY (REQ-XCH-017).';

-- Rollout: every ship is in the feed once, so a client holding a cursor learns typeStatus
-- without a new snapshot.
DO $$
BEGIN
    PERFORM exchange_record_ship_type_ships(st.id) FROM ship_type st;
END
$$;
