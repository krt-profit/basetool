-- REQ-P4K-051: a ship type whose game UUID is the GUID a recorded P4K move took it from takes its
-- P4K GUID as game UUID, as the move does itself, unless another ship type holds that GUID as its
-- game UUID. external_uuid and p4k_uuid are each unique on ship_type.
UPDATE ship_type ship
SET external_uuid = ship.p4k_uuid,
    version       = COALESCE(ship.version, 0) + 1,
    updated_at    = now()
WHERE ship.p4k_uuid IS NOT NULL
  AND ship.external_uuid <> ship.p4k_uuid
  AND EXISTS (SELECT 1
              FROM p4k_import_change move
              WHERE move.kind = 'SHIP'
                AND move.change_type = 'CHANGED'
                AND move.field_name = 'p4k_uuid'
                AND move.old_value = ship.external_uuid::text
                AND move.new_value = ship.p4k_uuid::text)
  AND NOT EXISTS (SELECT 1
                  FROM ship_type other
                  WHERE other.external_uuid = ship.p4k_uuid);
