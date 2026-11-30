-- REQ-XCH-058: the member's loaners have a change feed of their own, LOANER, beside SHIP.
ALTER TABLE exchange_change DROP CONSTRAINT IF EXISTS ck_exchange_change_resource;

ALTER TABLE exchange_change
    ADD CONSTRAINT ck_exchange_change_resource
        CHECK (resource IN ('BLUEPRINT', 'STOCK', 'SHIP', 'ORG_STOCK', 'BANK_REQUEST',
                            'REFINERY_ORDER', 'JOB_ORDER', 'LOANER'));

-- REQ-HANGAR-036: the reconciler keeps each loaner's granting types on its row and rewrites them
-- when a trigger changed them, which brings the loaner into the feed through the ship trigger.
ALTER TABLE ship
    ADD COLUMN loaner_granting_types UUID[] NOT NULL DEFAULT '{}',
    ADD CONSTRAINT ck_ship_granting_types_of_loaner
        CHECK (origin = 'LOANER' OR cardinality(loaner_granting_types) = 0);

COMMENT ON COLUMN ship.loaner_granting_types IS
    'The distinct types of the owner''s own ships that grant this loaner, as the reconciler last computed them; empty for a ship that is no loaner (REQ-HANGAR-036, REQ-XCH-058).';
COMMENT ON CONSTRAINT ck_ship_granting_types_of_loaner ON ship IS
    'Only a loaner row carries granting types (REQ-HANGAR-036).';

CREATE OR REPLACE FUNCTION exchange_ship_feed(p_origin VARCHAR)
RETURNS VARCHAR AS $$
    SELECT CASE WHEN p_origin = 'LOANER' THEN 'LOANER' ELSE 'SHIP' END;
$$ LANGUAGE sql IMMUTABLE;

COMMENT ON FUNCTION exchange_ship_feed(VARCHAR) IS
    'The change feed a ship row belongs to: LOANER for a loaner, SHIP for an own ship; a row''s origin never changes (REQ-XCH-017, REQ-XCH-058).';

CREATE OR REPLACE FUNCTION exchange_ship_changed()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP IN ('UPDATE', 'DELETE') THEN
        PERFORM exchange_record_change(OLD.owner_id, exchange_ship_feed(OLD.origin), OLD.id::text);
    END IF;
    IF TG_OP = 'INSERT'
       OR (TG_OP = 'UPDATE' AND NEW.owner_id IS DISTINCT FROM OLD.owner_id) THEN
        PERFORM exchange_record_change(NEW.owner_id, exchange_ship_feed(NEW.origin), NEW.id::text);
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

COMMENT ON TRIGGER trg_ship_exchange_change ON ship IS
    'Sequences every write of a ship row under its owner, in the ship feed for an own ship and in the loaner feed for a loaner (REQ-XCH-017, REQ-XCH-058).';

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
      FROM (SELECT es.owner_id AS user_id, exchange_ship_feed(es.origin) AS resource,
                   es.id::text AS entity_key
              FROM ship es
             WHERE es.location_id = ANY (p_locations)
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

COMMENT ON FUNCTION exchange_record_location_entries(UUID[]) IS
    'Re-announces every ship, loaner, stock lot, refinery order and org-stock lot at the given places, at most once per entry and writing transaction (REQ-XCH-018, REQ-XCH-058).';

CREATE OR REPLACE FUNCTION exchange_org_unit_changed()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.name IS DISTINCT FROM OLD.name OR NEW.shorthand IS DISTINCT FROM OLD.shorthand THEN
        PERFORM exchange_record_change(s.owner_id, exchange_ship_feed(s.origin), s.id::text)
           FROM ship s
          WHERE s.owning_org_unit_id = NEW.id;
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

COMMENT ON TRIGGER trg_org_unit_exchange_change ON org_unit IS
    'Re-announces every ship and loaner of a unit in the exchange ship and loaner feeds and its job orders of the client set when the unit''s name or shorthand changes, every lot of its pool in the org-stock feed when its name changes, and every booking request on its bank account in the BANK_REQUEST feed when its shorthand changes, so a client never keeps a stale unit; announces to every member the job orders they start or stop reading through the unit when it is activated or deactivated (REQ-XCH-017, REQ-XCH-042, REQ-XCH-058, REQ-BXCH-003, REQ-OXCH-003, ADR-0261).';

-- REQ-XCH-058: a hide mark that comes or goes brings the member's loaner of that type into the
-- loaner feed when the member holds one.
CREATE OR REPLACE FUNCTION exchange_record_held_loaner(p_owner UUID, p_ship_type UUID)
RETURNS VOID AS $$
BEGIN
    PERFORM exchange_record_change(s.owner_id, 'LOANER', s.id::text)
       FROM ship s
      WHERE s.owner_id = p_owner
        AND s.ship_type_id = p_ship_type
        AND s.origin = 'LOANER';
END;
$$ LANGUAGE plpgsql;

COMMENT ON FUNCTION exchange_record_held_loaner(UUID, UUID) IS
    'Announces a member''s loaner of one ship type in the loaner feed when the member holds one (REQ-XCH-058).';

CREATE OR REPLACE FUNCTION exchange_loaner_hidden_changed()
RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP IN ('UPDATE', 'DELETE') THEN
        PERFORM exchange_record_held_loaner(OLD.owner_id, OLD.ship_type_id);
    END IF;
    IF TG_OP IN ('INSERT', 'UPDATE') THEN
        PERFORM exchange_record_held_loaner(NEW.owner_id, NEW.ship_type_id);
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_hangar_loaner_hidden_exchange_change
AFTER INSERT OR DELETE OR UPDATE OF owner_id, ship_type_id ON hangar_loaner_hidden
FOR EACH ROW EXECUTE FUNCTION exchange_loaner_hidden_changed();

COMMENT ON TRIGGER trg_hangar_loaner_hidden_exchange_change ON hangar_loaner_hidden IS
    'Announces the member''s loaner of the mark''s type in the loaner feed when a hide mark is set, cleared or moves to another member or type, so its hidden flag is never stale (REQ-XCH-058, REQ-HANGAR-044).';
