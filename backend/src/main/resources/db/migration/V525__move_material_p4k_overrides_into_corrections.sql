-- REQ-P4K-024/025: a material's resource group and refined material change only through a curator's
-- P4K correction of its commodity record; each manual override becomes one and the flags go.
-- The author is the latest actor of the override's audit event, else the admin who resolved the
-- material's "no resource group" case; an override without either, or whose value has no P4K
-- identity, is not expressible as a correction and only loses its flag.
WITH group_override AS (
    SELECT m.p4k_uuid AS record_guid,
           c.p4k_uuid AS value_guid,
           COALESCE(
               (SELECT a.actor_user_id
                FROM audit_event a
                WHERE a.event_type = 'CATALOGUE_MATERIAL_P4K_OVERRIDE_SET'
                  AND a.subject_id = m.id
                  AND a.actor_user_id IS NOT NULL
                ORDER BY a.occurred_at DESC
                LIMIT 1),
               (SELECT rc.resolved_by
                FROM p4k_review_case rc
                WHERE rc.reason = 'NO_RESOURCE_GROUP'
                  AND rc.resolution = 'ASSIGN'
                  AND rc.row_id = m.id
                  AND rc.resolved_by IS NOT NULL
                ORDER BY rc.resolved_at DESC
                LIMIT 1)) AS created_by
    FROM material m
    JOIN material_category c ON c.id = m.category_id
    WHERE m.resource_group_manual
      AND m.p4k_uuid IS NOT NULL
      AND c.p4k_uuid IS NOT NULL
),
refined_override AS (
    SELECT m.p4k_uuid AS record_guid,
           r.p4k_subtype_uuid AS value_guid,
           (SELECT a.actor_user_id
            FROM audit_event a
            WHERE a.event_type = 'CATALOGUE_MATERIAL_P4K_OVERRIDE_SET'
              AND a.subject_id = m.id
              AND a.actor_user_id IS NOT NULL
            ORDER BY a.occurred_at DESC
            LIMIT 1) AS created_by
    FROM material m
    JOIN material r ON r.id = m.refined_material_id
    WHERE m.refined_material_manual
      AND m.p4k_uuid IS NOT NULL
      AND r.p4k_subtype_uuid IS NOT NULL
),
moved AS (
    SELECT record_guid, 'typeGuid' AS field_path, value_guid, created_by FROM group_override
    UNION ALL
    SELECT record_guid, 'refinedSubtypeGuid', value_guid, created_by FROM refined_override
)
INSERT INTO p4k_correction (id, version, created_at, updated_at, kind, record_guid, field_path,
                            source, corrected_value, reason_de, reason_en, created_by)
SELECT gen_random_uuid(), 0, now(), now(), 'COMMODITY', record_guid, field_path, 'CURATOR',
       '"' || value_guid::text || '"',
       'Aus einer manuellen Übersteuerung übernommen.',
       'Migrated from a manual override.',
       created_by
FROM moved
WHERE created_by IS NOT NULL
ON CONFLICT DO NOTHING;

ALTER TABLE material DROP COLUMN resource_group_manual;
ALTER TABLE material DROP COLUMN refined_material_manual;
