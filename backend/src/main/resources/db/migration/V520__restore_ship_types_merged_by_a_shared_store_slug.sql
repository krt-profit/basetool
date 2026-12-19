-- REQ-P4K-053, REQ-DATA-042: a ship type the RSI-slug twin rule merged away while the survivor's
-- own UEX listing carried the same store slug comes back from its merge snapshot, unless the merge
-- moved references or another ship type holds one of its unique values. A column the snapshot
-- predates takes the survivor's value. The store slug is the URL's last path segment, lower-cased.
WITH merged AS (
    SELECT redirect.id,
           redirect.retired_snapshot -> 'retiredShipType'   AS retired,
           redirect.retired_snapshot -> 'survivingShipType' AS survivor_then,
           survivor                                          AS survivor_now
    FROM ship_type_redirect redirect
             JOIN ship_type survivor ON survivor.id = redirect.canonical_id
    WHERE EXISTS (SELECT 1
                  FROM audit_event merge_event
                  WHERE merge_event.event_type = 'CATALOGUE_SHIP_TYPE_MERGED'
                    AND merge_event.details ~ ('(^| )retiredShipType=' || redirect.id || '( |$)')
                    AND merge_event.details ~ '(^| )reason=RSI_SLUG_OF_IDENTITY( |$)'
                    AND merge_event.details ~ '(^| )references=0( |$)')),
restorable AS (
    SELECT merged.id,
           jsonb_populate_record(merged.survivor_now, merged.retired) AS restored_row
    FROM merged
    WHERE merged.retired ->> 'p4k_uuid' IS NULL
      AND merged.retired ->> 'uex_vehicle_id' <> merged.survivor_then ->> 'uex_vehicle_id'
      AND lower(substring(btrim(merged.retired ->> 'url_store') FROM '([^/?#]+)/*(?:[?#].*)?$'))
          = lower(substring(btrim(merged.survivor_then ->> 'url_store')
                            FROM '([^/?#]+)/*(?:[?#].*)?$'))),
restored AS (
    INSERT INTO ship_type
        SELECT (restorable.restored_row).*
        FROM restorable
        WHERE NOT EXISTS (SELECT 1
                          FROM ship_type other
                          WHERE other.id = (restorable.restored_row).id
                             OR lower(other.name) = lower((restorable.restored_row).name)
                             OR other.uex_vehicle_id = (restorable.restored_row).uex_vehicle_id
                             OR other.external_uuid = (restorable.restored_row).external_uuid)
          AND ((restorable.restored_row).manufacturer_id IS NULL
            OR EXISTS (SELECT 1
                       FROM manufacturer
                       WHERE manufacturer.id = (restorable.restored_row).manufacturer_id))
          AND ((restorable.restored_row).p4k_seen_run_id IS NULL
            OR EXISTS (SELECT 1
                       FROM p4k_import_run
                       WHERE p4k_import_run.id = (restorable.restored_row).p4k_seen_run_id))
        RETURNING id)
DELETE
FROM ship_type_redirect
WHERE id IN (SELECT id FROM restored);
