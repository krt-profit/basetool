\set ON_ERROR_STOP on
\pset footer off
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL statement_timeout = '10s';
SET LOCAL lock_timeout = '2s';
SET LOCAL idle_in_transaction_session_timeout = '30s';
SET LOCAL max_parallel_workers_per_gather = 0;

-- The object of a place, and the GUID the exchange serves for it, resolve as in V562: the place's
-- own link, then its city's, then its space station's.
WITH place AS (
    SELECT l.id, l.city_id, l.space_station_id, l.reference_only,
           c.starmap_object_id AS city_object, s.starmap_object_id AS station_object,
           COALESCE(l.starmap_object_id, c.starmap_object_id, s.starmap_object_id) AS object_id,
           COALESCE(exchange_starmap_object_guid(l.starmap_object_id),
                    exchange_starmap_object_guid(c.starmap_object_id),
                    exchange_starmap_object_guid(s.starmap_object_id)) AS guid
      FROM location l
      LEFT JOIN city c ON c.id = l.city_id
      LEFT JOIN space_station s ON s.id = l.space_station_id
), section (name) AS (
    VALUES ('1_place_without_object'), ('2_place_reference_only'), ('3_places_share_object'),
           ('4_place_guid_differs'), ('5_place_id_is_object_id'), ('6_station_links_elsewhere'),
           ('7_station_not_referenced')
), hit (name, line) AS (
    SELECT '1_place_without_object',
           format('place=%s|city=%s|station=%s', id, city_id, space_station_id)
      FROM place
     WHERE object_id IS NULL
    UNION ALL
    SELECT '2_place_reference_only', format('place=%s', id)
      FROM place
     WHERE reference_only
    UNION ALL
    SELECT '3_places_share_object', format('object=%s|place=%s', object_id, id)
      FROM place
     WHERE object_id IN (SELECT object_id FROM place GROUP BY object_id HAVING count(*) > 1)
    UNION ALL
    SELECT '4_place_guid_differs', format('place=%s|object=%s', id, object_id)
      FROM place
     WHERE object_id IS NOT NULL
       AND guid IS DISTINCT FROM exchange_starmap_object_guid(object_id)
    UNION ALL
    SELECT '5_place_id_is_object_id', format('place=%s|object=%s', id, object_id)
      FROM place
     WHERE EXISTS (SELECT 1 FROM starmap_object o WHERE o.id = place.id)
    UNION ALL
    SELECT '6_station_links_elsewhere',
           format('place=%s|object=%s|city=%s|city_object=%s|station=%s|station_object=%s',
                  id, object_id, city_id, city_object, space_station_id, station_object)
      FROM place
     WHERE city_object <> object_id OR station_object <> object_id
    UNION ALL
    SELECT '7_station_not_referenced',
           format('place=%s|object=%s|city=%s|live=%s', p.id, p.object_id, c.id, c.is_available_live)
      FROM place p
      JOIN city c ON c.starmap_object_id = p.object_id
     WHERE NOT EXISTS (SELECT 1 FROM location l WHERE l.city_id = c.id)
    UNION ALL
    SELECT '7_station_not_referenced',
           format('place=%s|object=%s|station=%s|live=%s',
                  p.id, p.object_id, s.id, s.is_available_live)
      FROM place p
      JOIN space_station s ON s.starmap_object_id = p.object_id
     WHERE NOT EXISTS (SELECT 1 FROM location l WHERE l.space_station_id = s.id)
), numbered AS (
    SELECT name, line, row_number() OVER (PARTITION BY name ORDER BY line) AS part
      FROM hit
)
SELECT name || '|' || line
  FROM (SELECT s.name, 0 AS part, 'count=' || count(h.name) AS line
          FROM section s
          LEFT JOIN hit h ON h.name = s.name
         GROUP BY s.name
        UNION ALL
        SELECT name, part, line FROM numbered WHERE part <= 100) report
 ORDER BY name, part
 LIMIT 800;

WITH foreign_key AS (
    SELECT conrelid::regclass AS tab, conname, cardinality(conkey) AS columns, convalidated
      FROM pg_constraint
     WHERE contype = 'f' AND confrelid = 'starmap_object'::regclass
)
SELECT line
  FROM (SELECT 0 AS part, '8_unfit_foreign_key|count=' || count(*) AS line
          FROM foreign_key
         WHERE columns <> 1 OR NOT convalidated
        UNION ALL
        SELECT 1, format('8_unfit_foreign_key|table=%s|constraint=%s|columns=%s|validated=%s',
                         tab, conname, columns, convalidated)
          FROM foreign_key
         WHERE columns <> 1 OR NOT convalidated
        UNION ALL
        SELECT 2, '8_foreign_keys|count=' || count(*)
          FROM foreign_key) report
 ORDER BY part, line
 LIMIT 100;

SELECT line
  FROM (SELECT '9_rows|location=' || count(*) AS line FROM location
        UNION ALL
        SELECT '9_rows|starmap_object=' || count(*) FROM starmap_object
        UNION ALL
        SELECT '9_rows|city=' || count(*) FROM city
        UNION ALL
        SELECT '9_rows|space_station=' || count(*) FROM space_station
        UNION ALL
        SELECT '9_rows|terminal=' || count(*) FROM terminal
        UNION ALL
        SELECT '9_rows|shop=' || count(*) FROM shop
        UNION ALL
        SELECT '9_rows|open_review_case=' || count(*) FROM p4k_review_case WHERE status = 'OPEN') report
 ORDER BY line
 LIMIT 10;

WITH old_transaction AS (
    SELECT pid, state, extract(epoch FROM clock_timestamp() - xact_start)::bigint AS seconds
      FROM pg_stat_activity
     WHERE datname = current_database()
       AND pid <> pg_backend_pid()
       AND xact_start < clock_timestamp() - INTERVAL '1 minute'
)
SELECT line
  FROM (SELECT 0 AS part, '10_old_transaction|count=' || count(*) AS line
          FROM old_transaction
        UNION ALL
        SELECT 1, format('10_old_transaction|pid=%s|state=%s|seconds=%s', pid, state, seconds)
          FROM old_transaction) report
 ORDER BY part, line
 LIMIT 50;

ROLLBACK;
