-- A storage place sits on its own starmap object, else on its city's, else on its space station's.
CREATE TEMPORARY TABLE place_object ON COMMIT DROP AS
SELECT l.id AS place_id,
       COALESCE(l.starmap_object_id, c.starmap_object_id, s.starmap_object_id) AS object_id,
       l.reference_only,
       COALESCE(exchange_starmap_object_guid(l.starmap_object_id),
                exchange_starmap_object_guid(c.starmap_object_id),
                exchange_starmap_object_guid(s.starmap_object_id)) AS guid
  FROM location l
  LEFT JOIN city c ON c.id = l.city_id
  LEFT JOIN space_station s ON s.id = l.space_station_id;

DO $$
DECLARE
    v_problems TEXT;
BEGIN
    SELECT string_agg(found.problem || ': ' || found.ids, '; ' ORDER BY found.problem)
      INTO v_problems
      FROM (SELECT 'storage places without a starmap object' AS problem,
                   string_agg(place_id::text, ', ' ORDER BY place_id) AS ids
              FROM place_object
             WHERE object_id IS NULL
            UNION ALL
            SELECT 'storage places marked reference_only',
                   string_agg(place_id::text, ', ' ORDER BY place_id)
              FROM place_object
             WHERE reference_only
            UNION ALL
            SELECT 'storage places sharing starmap object ' || object_id,
                   string_agg(place_id::text, ', ' ORDER BY place_id)
              FROM place_object
             WHERE object_id IS NOT NULL
             GROUP BY object_id
            HAVING count(*) > 1
            UNION ALL
            SELECT 'storage places whose GUID is not their starmap object''s',
                   string_agg(place_id::text, ', ' ORDER BY place_id)
              FROM place_object
             WHERE object_id IS NOT NULL
               AND guid IS DISTINCT FROM exchange_starmap_object_guid(object_id)
            UNION ALL
            SELECT 'storage places whose id is already a starmap object''s',
                   string_agg(place_id::text, ', ' ORDER BY place_id)
              FROM place_object
             WHERE EXISTS (SELECT 1 FROM starmap_object o WHERE o.id = place_id)) found
     WHERE found.ids IS NOT NULL;
    IF v_problems IS NOT NULL THEN
        RAISE EXCEPTION USING ERRCODE = '23514',
            MESSAGE = 'Storage places cannot share one id with their starmap objects: '
                      || v_problems,
            HINT = 'Nothing was changed. RELEASE_1.31.0_PRODUCTION_RUNBOOK.md in the repository'
                   || ' describes how to resolve each finding.';
    END IF;
END;
$$;

DROP TRIGGER trg_location_exchange_change ON location;
DROP TRIGGER trg_city_exchange_change ON city;
DROP TRIGGER trg_space_station_exchange_change ON space_station;
DROP TRIGGER trg_starmap_object_exchange_change ON starmap_object;

CREATE TABLE starmap_object_redirect (
    id           UUID                     PRIMARY KEY,
    canonical_id UUID                     NOT NULL,
    version      BIGINT                   NOT NULL DEFAULT 0,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT chk_starmap_object_redirect_distinct CHECK (id <> canonical_id)
);

COMMENT ON TABLE starmap_object_redirect IS
    'A former starmap object id as an alias of another object, which the exchange catalogue publishes as a redirect (REQ-CATX-008, REQ-P4K-115). An alias follows its game object: when a storage place moves to another object, the alias names the row that holds the old object''s GUID (REQ-P4K-117).';

INSERT INTO starmap_object_redirect (id, canonical_id)
SELECT object_id, place_id
  FROM place_object;

ALTER TABLE location
    DROP CONSTRAINT ck_location_place,
    DROP COLUMN starmap_object_id,
    DROP COLUMN reference_only;

-- The digest P4kValueOrigins stores for an id: the first 16 bytes of the SHA-256 over the UUID tag
-- 0x08 and the id's 16 bytes, as URL-safe Base64 without padding.
CREATE FUNCTION pg_temp.origin_digest(p_id UUID)
RETURNS TEXT AS $$
    SELECT rtrim(translate(encode(substring(sha256('\x08'::bytea || uuid_send(p_id)) FROM 1 FOR 16),
                                  'base64'), '+/', '-_'), '=');
$$ LANGUAGE sql IMMUTABLE;

DO $$
DECLARE
    v_fk RECORD;
BEGIN
    CREATE TEMPORARY TABLE object_reference ON COMMIT DROP AS
    SELECT con.conrelid::regclass AS tab, con.conname, att.attname AS col,
           EXISTS (SELECT 1
                     FROM pg_attribute org
                    WHERE org.attrelid = con.conrelid
                      AND org.attname = 'p4k_value_origins'
                      AND NOT org.attisdropped) AS attested
      FROM pg_constraint con
      JOIN pg_attribute att ON att.attrelid = con.conrelid AND att.attnum = con.conkey[1]
     WHERE con.contype = 'f' AND con.confrelid = 'starmap_object'::regclass;

    FOR v_fk IN SELECT * FROM object_reference LOOP
        EXECUTE format('ALTER TABLE %s ALTER CONSTRAINT %I DEFERRABLE INITIALLY DEFERRED',
                       v_fk.tab, v_fk.conname);
    END LOOP;

    FOR v_fk IN SELECT * FROM object_reference LOOP
        IF v_fk.attested THEN
            EXECUTE format(
                'UPDATE %1$s t
                    SET p4k_value_origins = jsonb_set(
                            t.p4k_value_origins, ARRAY[%3$L, ''digest''],
                            to_jsonb(pg_temp.origin_digest(r.canonical_id)))
                   FROM starmap_object_redirect r
                  WHERE t.%2$I = r.id
                    AND t.p4k_value_origins #>> ARRAY[%3$L, ''digest'']
                        = pg_temp.origin_digest(r.id)',
                v_fk.tab, v_fk.col, v_fk.col);
        END IF;
        EXECUTE format(
            'UPDATE %1$s t SET %2$I = r.canonical_id
               FROM starmap_object_redirect r
              WHERE t.%2$I = r.id',
            v_fk.tab, v_fk.col);
    END LOOP;

    UPDATE starmap_object o SET id = r.canonical_id
      FROM starmap_object_redirect r
     WHERE o.id = r.id;

    SET CONSTRAINTS ALL IMMEDIATE;

    FOR v_fk IN SELECT * FROM object_reference LOOP
        EXECUTE format('ALTER TABLE %s ALTER CONSTRAINT %I NOT DEFERRABLE',
                       v_fk.tab, v_fk.conname);
    END LOOP;
END;
$$;

UPDATE p4k_review_case p SET row_id = r.canonical_id
  FROM starmap_object_redirect r
 WHERE p.kind = 'STARMAP_OBJECT' AND p.row_id = r.id;

UPDATE p4k_review_case p SET other_row_id = r.canonical_id
  FROM starmap_object_redirect r
 WHERE p.kind = 'STARMAP_OBJECT' AND p.other_row_id = r.id;

ALTER TABLE location
    ADD CONSTRAINT fk_location_starmap_object FOREIGN KEY (id) REFERENCES starmap_object (id);

COMMENT ON COLUMN location.id IS
    'The storage place''s id and that of the starmap object it stands for (REQ-P4K-115, ADR-0480).';

ALTER TABLE starmap_object_redirect
    ADD CONSTRAINT fk_starmap_object_redirect_canonical
        FOREIGN KEY (canonical_id) REFERENCES starmap_object (id);

CREATE INDEX idx_starmap_object_redirect_canonical ON starmap_object_redirect (canonical_id);

DROP FUNCTION exchange_location_ref_of(TEXT, UUID, UUID, UUID);
DROP FUNCTION exchange_location_ref(TEXT, INTEGER, INTEGER, UUID, UUID, UUID);

-- Mirrors ExchangeLocationDto: a city link wins over a space-station link, an id below 1 is no
-- link, and the GUID is that of the place's own starmap object.
CREATE FUNCTION exchange_location_ref(
    p_name TEXT, p_uex_city INTEGER, p_uex_station INTEGER, p_guid UUID)
RETURNS JSONB AS $$
    SELECT jsonb_build_object(
        'name', p_name,
        'uex', CASE WHEN p_uex_city > 0
                    THEN jsonb_build_object('kind', 'CITY', 'id', p_uex_city)
                    WHEN p_uex_station > 0
                    THEN jsonb_build_object('kind', 'SPACE_STATION', 'id', p_uex_station) END,
        'guid', p_guid);
$$ LANGUAGE sql IMMUTABLE;

COMMENT ON FUNCTION exchange_location_ref(TEXT, INTEGER, INTEGER, UUID) IS
    'The location reference {name, uex, guid} the stock, org-stock and ship feeds serialise, built from its parts (REQ-XCH-018).';

CREATE FUNCTION exchange_location_ref_of(p_name TEXT, p_city UUID, p_station UUID, p_place UUID)
RETURNS JSONB AS $$
    SELECT exchange_location_ref(p_name, rc.id_city, rs.id_space_station,
                                 exchange_starmap_object_guid(p_place))
      FROM (SELECT 1) one
      LEFT JOIN city rc ON rc.id = p_city
      LEFT JOIN space_station rs ON rs.id = p_station;
$$ LANGUAGE sql STABLE;

COMMENT ON FUNCTION exchange_location_ref_of(TEXT, UUID, UUID, UUID) IS
    'The location reference a place with this name, city, space station and id serialises to, read against the current city, space station and starmap rows (REQ-XCH-018).';

CREATE OR REPLACE FUNCTION exchange_location_changed()
RETURNS TRIGGER AS $$
BEGIN
    IF exchange_location_ref_of(OLD.name, OLD.city_id, OLD.space_station_id, OLD.id)
       IS DISTINCT FROM
       exchange_location_ref_of(NEW.name, NEW.city_id, NEW.space_station_id, NEW.id)
    THEN
        PERFORM exchange_record_location_entries(ARRAY[NEW.id]);
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_location_exchange_change
AFTER UPDATE OF name, city_id, space_station_id ON location
FOR EACH ROW
WHEN (NEW.name IS DISTINCT FROM OLD.name
      OR NEW.city_id IS DISTINCT FROM OLD.city_id
      OR NEW.space_station_id IS DISTINCT FROM OLD.space_station_id)
EXECUTE FUNCTION exchange_location_changed();

COMMENT ON TRIGGER trg_location_exchange_change ON location IS
    'Re-announces the ships, stock lots and org-stock lots at a place when its name or UEX link changes what its location reference serialises to (REQ-XCH-018).';

CREATE OR REPLACE FUNCTION exchange_city_changed()
RETURNS TRIGGER AS $$
BEGIN
    PERFORM exchange_record_location_entries(ARRAY(
        SELECT cl.id
          FROM location cl
          LEFT JOIN space_station cs ON cs.id = cl.space_station_id
         WHERE cl.city_id = NEW.id
           AND exchange_location_ref(cl.name, OLD.id_city, cs.id_space_station,
                                     exchange_starmap_object_guid(cl.id))
               IS DISTINCT FROM
               exchange_location_ref_of(cl.name, cl.city_id, cl.space_station_id, cl.id)));
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_city_exchange_change
AFTER UPDATE OF id_city ON city
FOR EACH ROW
WHEN (NEW.id_city IS DISTINCT FROM OLD.id_city)
EXECUTE FUNCTION exchange_city_changed();

COMMENT ON TRIGGER trg_city_exchange_change ON city IS
    'Re-announces the entries at the places on a city when its UEX id changes what their location reference serialises to (REQ-XCH-018).';

CREATE OR REPLACE FUNCTION exchange_space_station_changed()
RETURNS TRIGGER AS $$
BEGIN
    PERFORM exchange_record_location_entries(ARRAY(
        SELECT sl.id
          FROM location sl
          LEFT JOIN city sc ON sc.id = sl.city_id
         WHERE sl.space_station_id = NEW.id
           AND exchange_location_ref(sl.name, sc.id_city, OLD.id_space_station,
                                     exchange_starmap_object_guid(sl.id))
               IS DISTINCT FROM
               exchange_location_ref_of(sl.name, sl.city_id, sl.space_station_id, sl.id)));
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_space_station_exchange_change
AFTER UPDATE OF id_space_station ON space_station
FOR EACH ROW
WHEN (NEW.id_space_station IS DISTINCT FROM OLD.id_space_station)
EXECUTE FUNCTION exchange_space_station_changed();

COMMENT ON TRIGGER trg_space_station_exchange_change ON space_station IS
    'Re-announces the entries at the places on a space station when its UEX id changes what their location reference serialises to (REQ-XCH-018).';

CREATE OR REPLACE FUNCTION exchange_starmap_object_changed()
RETURNS TRIGGER AS $$
BEGIN
    PERFORM exchange_record_location_entries(ARRAY(SELECT id FROM location WHERE id = NEW.id));
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_starmap_object_exchange_change
AFTER UPDATE OF p4k_uuid, p4k_deleted_at, p4k_hidden_at ON starmap_object
FOR EACH ROW
WHEN (exchange_starmap_guid(NEW.p4k_uuid, NEW.p4k_deleted_at, NEW.p4k_hidden_at)
      IS DISTINCT FROM exchange_starmap_guid(OLD.p4k_uuid, OLD.p4k_deleted_at, OLD.p4k_hidden_at))
EXECUTE FUNCTION exchange_starmap_object_changed();

COMMENT ON TRIGGER trg_starmap_object_exchange_change ON starmap_object IS
    'Re-announces the entries at the storage place on a starmap object when the GUID the object gives changes, by a new GUID, the sweep''s stamp or an admin''s hiding (REQ-XCH-018).';
