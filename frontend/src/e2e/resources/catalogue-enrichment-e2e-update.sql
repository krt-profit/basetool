UPDATE ship_type SET vehicle_inventory_scu = 1.42, scwiki_game_version_seen = 'E2E-BUILD-B',
    version = version + 1, updated_at = now()
WHERE id = '0e2e0000-0000-4000-8000-000000009201';

INSERT INTO p4k_import_run (id, channel, build_branch, build_version, change_number, build_id,
                            created_by, applied_at)
VALUES ('0e2e0000-0000-4000-8000-000000009342', 'LIVE', 'sc-alpha-e2e-catalogue', 'E2E-BUILD-B',
        2, 'e2e-catalogue', '00000000-0000-0000-0000-000000000000', now())
ON CONFLICT (id) DO NOTHING;

UPDATE game_item SET wiki_metadata = jsonb_set(wiki_metadata, '{gameVersion}', '"E2E-BUILD-B"'),
    name = 'E2E Renamed Evidence Rifle',
    p4k_seen_run_id = '0e2e0000-0000-4000-8000-000000009342',
    class_name = 'e2e_corrected_rifle', version = version + 1, updated_at = now()
WHERE id = '0e2e0000-0000-4000-8000-000000009301';

INSERT INTO p4k_correction (id, created_at, updated_at, kind, record_guid, field_path, source,
                            corrected_value, raw_value, last_seen_raw_value, reason_de, reason_en,
                            created_by, last_applied_run_id)
SELECT correction.id::uuid, now(), now(), 'ITEM', item.p4k_uuid, correction.path, 'CURATOR',
       to_json(correction.target)::text, correction.raw, correction.seen, correction.de, correction.en,
       '00000000-0000-0000-0000-000000000000', item.p4k_seen_run_id
FROM game_item item
CROSS JOIN LATERAL (VALUES
    ('0e2e0000-0000-4000-8000-000000009343', 'className', item.class_name,
     '"e2e_initial_raw_rifle"', '"e2e_current_raw_rifle"',
     'Der Export nennt die falsche Klasse.', 'The export lists the wrong class.'),
    ('0e2e0000-0000-4000-8000-000000009344', 'name.en', item.name,
     '"E2E Catalogue Evidence Rifle"', '"E2E Catalogue Evidence Rifle"',
     'Der Export nennt den alten Namen.', 'The export lists the old name.')
) AS correction(id, path, target, raw, seen, de, en)
WHERE item.id = '0e2e0000-0000-4000-8000-000000009301'
ON CONFLICT (id) DO NOTHING;

UPDATE blueprint SET wiki_metadata = jsonb_set(wiki_metadata, '{gameVersion}', '"E2E-BUILD-B"'),
    version = version + 1, updated_at = now()
WHERE id = '0e2e0000-0000-4000-8000-000000009401';
