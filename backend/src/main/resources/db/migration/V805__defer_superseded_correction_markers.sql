-- Analyze the retained report separately so the recursive joins see the actual input size.
CREATE TEMPORARY TABLE _v805_live ON COMMIT DROP AS
    SELECT id, last_applied_run_id AS run_id, kind, record_guid AS guid, source, field_path,
           field_path || COALESCE('[' || list_index || ']', '') AS field_name,
           corrected_value
    FROM p4k_correction
    WHERE last_applied_run_id IS NOT NULL AND lifted_at IS NULL AND NOT replacement_pending;
ANALYZE _v805_live;

CREATE TEMPORARY TABLE _v805_steps ON COMMIT DROP AS
    SELECT run_id, kind, guid, position, field_name, old_value, new_value
    FROM p4k_import_change
    JOIN (SELECT DISTINCT run_id, kind, guid FROM _v805_live) AS records USING (run_id, kind, guid)
    WHERE change_type = 'CORRECTED';
ANALYZE _v805_steps;

CREATE TEMPORARY TABLE _v805_paths ON COMMIT DROP AS
WITH RECURSIVE parsed AS (
    SELECT run_id, kind, guid, position, field_name, new_value, address.*,
           max(position) FILTER (WHERE new_value = 'null' AND right(field_name, 1) = ']')
               OVER (PARTITION BY run_id, kind, guid ORDER BY position
                     GROUPS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING) AS previous_removal
    FROM _v805_steps
    CROSS JOIN LATERAL (
        SELECT count(*)::integer AS path_length,
               array_agg(part[1] ORDER BY depth) AS components,
               array_agg(part[2]::integer ORDER BY depth) AS indices,
               array_agg(part[3] ORDER BY depth) AS selector_keys,
               array_agg(part[4] ORDER BY depth) AS selector_values
        FROM regexp_matches(field_name,
                            '([[:alnum:]]+)(?:\[(?:([0-9]+)|([[:alnum:]]+)=([^]]+))\])?', 'g')
             WITH ORDINALITY AS path(part, depth)
    ) AS address
), rewound AS (
    -- Compare positional paths in the original export by undoing preceding removals in reverse.
    SELECT run_id, kind, guid, position, previous_removal, components, indices
    FROM parsed
    UNION ALL
    SELECT candidate.run_id, candidate.kind, candidate.guid, candidate.position, removed.previous_removal,
           candidate.components,
           CASE WHEN removed.components = candidate.components[1:removed.path_length]
                  AND removed.indices[1:removed.path_length - 1] = candidate.indices[1:removed.path_length - 1]
                  AND removed.indices[removed.path_length] <= candidate.indices[removed.path_length]
                THEN candidate.indices[1:removed.path_length - 1]
                     || (candidate.indices[removed.path_length] + 1)
                     || candidate.indices[removed.path_length + 1:]
                ELSE candidate.indices END
    FROM rewound AS candidate
    JOIN parsed AS removed USING (run_id, kind, guid)
    WHERE removed.position = candidate.previous_removal
), ambiguous AS MATERIALIZED (
    -- The report cannot equate a named parent with the position of a nested removal.
    SELECT DISTINCT target.run_id, target.kind, target.guid, target.position
    FROM parsed AS target JOIN parsed AS removed USING (run_id, kind, guid)
    WHERE removed.position < target.position AND removed.new_value = 'null'
      AND removed.components = target.components[1:removed.path_length]
      AND removed.indices[removed.path_length] <= target.indices[removed.path_length]
      AND (array_to_string(removed.selector_keys, '') <> ''
           OR array_to_string(target.selector_keys[1:removed.path_length - 1], '') <> '')
)
SELECT run_id, kind, guid, position, field_name, path_length, parsed.components,
       COALESCE(new_value = 'null' AND right(field_name, 1) = ']', FALSE) AS removal,
       CASE WHEN ambiguous.position IS NULL THEN rewound.indices END AS indices,
       selector_keys, selector_values,
       ambiguous.position IS NOT NULL OR rewound.indices IS DISTINCT FROM parsed.indices AS shifted
FROM parsed JOIN rewound USING (run_id, kind, guid, position)
LEFT JOIN ambiguous USING (run_id, kind, guid, position)
WHERE rewound.previous_removal IS NULL;
CREATE INDEX ON _v805_paths (run_id, kind, guid, position);
ANALYZE _v805_paths;

WITH observations AS (
    SELECT live.id, run_id, kind, guid, field_name, steps.position,
           -- Game texts omit both values. The report cuts JSON at 255 Java UTF-16 code units.
           ((steps.old_value IS NULL AND steps.new_value IS NULL)
            OR steps.new_value = live.corrected_value
            OR (starts_with(live.corrected_value, steps.new_value)
                AND length(steps.new_value)
                    + regexp_count(steps.new_value COLLATE "C", '[^\u0001-\uFFFF]') = 255)
           ) AS possible_match
    FROM _v805_live AS live
    JOIN _v805_steps AS steps USING (run_id, kind, guid, field_name)
), targets AS (
    SELECT id, bool_or(possible_match) AS matched
    FROM observations
    GROUP BY id
), redirected AS (
    -- A shifted or renamed selector can reach an entry whose original raw value is absent.
    SELECT observations.id
    FROM observations JOIN _v805_paths AS paths USING (run_id, kind, guid, field_name, position)
    WHERE observations.possible_match AND paths.shifted
    UNION
    SELECT observations.id
    FROM observations
    JOIN _v805_paths AS selected USING (run_id, kind, guid, field_name, position)
    JOIN _v805_paths AS prior USING (run_id, kind, guid)
    CROSS JOIN LATERAL generate_subscripts(selected.selector_keys, 1) AS selector(depth)
    WHERE observations.possible_match AND prior.position < selected.position
      AND selected.selector_keys[depth] IS NOT NULL
      AND NOT EXISTS (
          SELECT 1 FROM generate_series(1, depth - 1) AS parent(level)
          WHERE selected.indices[level] <> prior.indices[level]
      )
      AND ((prior.path_length <= depth AND prior.components = selected.components[1:prior.path_length])
           OR prior.components = array_append(selected.components[1:depth], selected.selector_keys[depth]))
), superseded AS (
    SELECT DISTINCT observations.id
    FROM observations
    JOIN _v805_paths AS earlier USING (run_id, kind, guid, field_name, position)
    JOIN _v805_paths AS later USING (run_id, kind, guid)
    WHERE observations.possible_match AND later.position > earlier.position
      AND later.components = earlier.components[1:later.path_length]
      -- A later removal at the same depth always consumes another entry.
      AND NOT (earlier.removal AND later.removal AND earlier.path_length = later.path_length)
      -- A differing selector proves disjointness only while the selected entries stay distinct.
      AND NOT EXISTS (
          SELECT 1
          FROM generate_subscripts(later.components, 1) AS selector(depth)
          WHERE earlier.indices[depth] <> later.indices[depth]
          OR (earlier.selector_keys[depth] = later.selector_keys[depth]
              AND earlier.selector_values[depth] <> later.selector_values[depth]
              AND NOT EXISTS (
                  SELECT 1
                  FROM _v805_paths AS mutation
                  WHERE (mutation.run_id, mutation.kind, mutation.guid) =
                        (earlier.run_id, earlier.kind, earlier.guid)
                    AND mutation.position >= earlier.position AND mutation.position < later.position
                    AND mutation.components IN (
                        earlier.components[1:depth],
                        array_append(earlier.components[1:depth], earlier.selector_keys[depth])
                    )
              ))
      )
), uncertain AS (
    SELECT DISTINCT live.id
    FROM _v805_live AS live JOIN _v805_steps AS steps USING (run_id, kind, guid)
    WHERE live.field_path LIKE '%[%'
      AND split_part(split_part(steps.field_name, '[', 1), '.', 1)
          = split_part(split_part(live.field_path, '[', 1), '.', 1)
      AND ((steps.new_value = 'null' AND right(steps.field_name, 1) = ']')
           -- Storage sorts ports, omits slotless containers and groups mounts by vehicle.
           OR steps.field_name IN ('ports', 'ports.ports', 'defaultMounts', 'defaultMounts.vehicles')
           OR (steps.field_name LIKE 'ports.ports[%]' AND steps.field_name NOT LIKE '%].%')
           OR (live.field_path LIKE 'ports.ports[%' AND EXISTS (
               SELECT 1
               FROM game_item AS item JOIN game_item_port AS port ON port.game_item_id = item.id
               WHERE item.p4k_uuid = live.guid AND port.p4k_value_origin IS NULL
           ))
           OR live.field_path ~ '^cargoContainers\[[0-9]+\]'
           OR (steps.field_name LIKE 'cargoContainers[%'
               AND (right(steps.field_name, 1) = ']' OR steps.field_name LIKE '%].slot'))
           OR (live.field_path LIKE 'defaultMounts.vehicles[%'
               AND live.field_path NOT LIKE 'defaultMounts.vehicles[vehicleGuid=%')
           OR (live.field_path LIKE '%=%'
               AND (right(steps.field_name, 1) = ']'
                    OR strpos(live.field_path, '[' || split_part(steps.field_name, '.', -1) || '=') > 0)))
), decisions AS (
    SELECT live.id, (source = 'CURATOR' AND NOT targets.matched)
                    OR superseded.id IS NOT NULL OR redirected.id IS NOT NULL AS pending,
           CASE WHEN field_path LIKE '%[%' AND uncertain.id IS NULL THEN field_path END AS placement
    FROM _v805_live AS live
    JOIN targets USING (id)
    LEFT JOIN superseded USING (id)
    LEFT JOIN redirected USING (id)
    LEFT JOIN uncertain USING (id)
)
UPDATE p4k_correction AS correction
SET replacement_pending = decisions.pending, placement_path = decisions.placement
FROM decisions
WHERE correction.id = decisions.id AND (decisions.pending OR decisions.placement IS NOT NULL);
