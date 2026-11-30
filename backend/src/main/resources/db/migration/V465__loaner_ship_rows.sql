-- REQ-HANGAR-035: a loaner is a ship row the system keeps, with origin LOANER and nothing a
-- member writes beyond its location, fitted mark and unit.
ALTER TABLE ship DROP CONSTRAINT IF EXISTS ck_ship_origin;

ALTER TABLE ship ADD CONSTRAINT ck_ship_origin
    CHECK (origin IN ('PLEDGE', 'IN_GAME', 'UNKNOWN', 'LOANER'));

ALTER TABLE ship ADD CONSTRAINT ck_ship_loaner_fields
    CHECK (origin <> 'LOANER'
           OR (name IS NULL AND insurance IS NULL AND pledge_id IS NULL AND pledge_date IS NULL
               AND pledge_cost IS NULL AND pledge_cost_currency IS NULL AND meltable IS NULL
               AND giftable IS NULL AND NOT origin_locked));

CREATE UNIQUE INDEX uq_ship_loaner_per_owner_and_type
    ON ship (owner_id, ship_type_id)
    WHERE origin = 'LOANER';

COMMENT ON COLUMN ship.origin IS
    'Whether the ship was pledged, bought in-game or is of unknown origin, as the owner or an admin chose it, part of the row version (REQ-HANGAR-017); LOANER marks a loaner the system keeps, set only by the reconciler and never changed (REQ-HANGAR-035).';
COMMENT ON CONSTRAINT ck_ship_loaner_fields ON ship IS
    'A loaner row carries no name, insurance, pledge data or origin lock (REQ-HANGAR-035).';
COMMENT ON INDEX uq_ship_loaner_per_owner_and_type IS
    'At most one loaner of each type per member; the reconciler inserts against it with ON CONFLICT DO NOTHING (REQ-HANGAR-035, REQ-HANGAR-036).';

-- REQ-XCH-017: the exchange ship feed carries the member's own ships only, never a loaner row.
CREATE OR REPLACE FUNCTION exchange_ship_changed()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP IN ('UPDATE', 'DELETE') AND OLD.origin <> 'LOANER' THEN
        PERFORM exchange_record_change(OLD.owner_id, 'SHIP', OLD.id::text);
    END IF;
    IF (TG_OP = 'INSERT' AND NEW.origin <> 'LOANER')
       OR (TG_OP = 'UPDATE' AND NEW.origin <> 'LOANER'
           AND NEW.owner_id IS DISTINCT FROM OLD.owner_id) THEN
        PERFORM exchange_record_change(NEW.owner_id, 'SHIP', NEW.id::text);
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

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
       AND s.origin <> 'LOANER'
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

CREATE OR REPLACE FUNCTION exchange_record_location_entries(p_locations UUID[])
RETURNS VOID AS $$
DECLARE
    v_tx BIGINT := (pg_current_xact_id()::text)::bigint;
BEGIN
    IF cardinality(p_locations) = 0 THEN
        RETURN;
    END IF;
    INSERT INTO exchange_change
        (user_id, resource, entity_key, source_channel, source_client, source_key,
         source_patch_change)
    SELECT held.user_id, held.resource, held.entity_key,
           src.channel, src.client, src.installation_key, src.patch_change
      FROM (SELECT es.owner_id AS user_id, 'SHIP' AS resource, es.id::text AS entity_key
              FROM ship es
             WHERE es.location_id = ANY (p_locations)
               AND es.origin <> 'LOANER'
            UNION
            SELECT ei.user_id, 'STOCK',
                   exchange_stock_lot_key(ei.material_id, ei.game_item_id, ei.location_id,
                                          ei.quality, ei.stolen)
              FROM inventory_item ei
             WHERE ei.location_id = ANY (p_locations)
            UNION
            SELECT er.owner_id, 'REFINERY_ORDER', er.id::text
              FROM refinery_order er
             WHERE er.location_id = ANY (p_locations)) held
      JOIN app_user eu ON eu.id = held.user_id
     CROSS JOIN exchange_change_source() src
     WHERE NOT EXISTS (SELECT 1
                         FROM exchange_change ec
                        WHERE ec.user_id = held.user_id
                          AND ec.resource = held.resource
                          AND ec.entity_key = held.entity_key
                          AND ec.tx = v_tx)
     ORDER BY held.user_id, held.resource, held.entity_key;
    INSERT INTO exchange_change
        (org_unit_id, resource, entity_key, source_channel, source_client, source_key,
         source_patch_change)
    SELECT pooled.unit_id, 'ORG_STOCK', pooled.entity_key,
           src.channel, src.client, src.installation_key, src.patch_change
      FROM (SELECT DISTINCT oi.owning_org_unit_id AS unit_id,
                   exchange_org_stock_lot_key(oi.owning_org_unit_id, oi.material_id,
                                              oi.game_item_id, oi.location_id, oi.quality,
                                              oi.stolen) AS entity_key
              FROM inventory_item oi
             WHERE oi.location_id = ANY (p_locations)
               AND NOT oi.personal AND oi.owning_org_unit_id IS NOT NULL) pooled
      JOIN org_unit eo ON eo.id = pooled.unit_id
     CROSS JOIN exchange_change_source() src
     WHERE NOT EXISTS (SELECT 1
                         FROM exchange_change oc
                        WHERE oc.org_unit_id = pooled.unit_id
                          AND oc.tx = v_tx
                          AND oc.resource = 'ORG_STOCK'
                          AND oc.entity_key = pooled.entity_key)
     ORDER BY pooled.unit_id, pooled.entity_key;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION exchange_org_unit_changed()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.name IS DISTINCT FROM OLD.name OR NEW.shorthand IS DISTINCT FROM OLD.shorthand THEN
        PERFORM exchange_record_change(s.owner_id, 'SHIP', s.id::text)
           FROM ship s
          WHERE s.owning_org_unit_id = NEW.id
            AND s.origin <> 'LOANER';
        PERFORM exchange_announce_job_order(uo.job_order_id)
           FROM exchange_job_orders_of_unit(NEW.id, FALSE) AS uo(job_order_id);
    END IF;
    IF NEW.name IS DISTINCT FROM OLD.name THEN
        PERFORM exchange_record_org_pool(NEW.id);
    END IF;
    IF NEW.shorthand IS DISTINCT FROM OLD.shorthand THEN
        PERFORM exchange_record_bank_requests_of_accounts(
            ARRAY(SELECT a.id FROM bank_account a WHERE a.org_unit_id = NEW.id));
    END IF;
    IF NEW.active IS DISTINCT FROM OLD.active THEN
        PERFORM exchange_announce_job_orders_of_unit_to_member(m.user_id, NEW.id, NOT NEW.active)
           FROM org_unit_membership m
          WHERE m.org_unit_id = NEW.id;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;
