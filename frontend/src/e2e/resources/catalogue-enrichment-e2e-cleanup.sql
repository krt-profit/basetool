DELETE FROM p4k_correction WHERE id IN ('0e2e0000-0000-4000-8000-000000009343',
                                       '0e2e0000-0000-4000-8000-000000009344');
UPDATE game_item SET p4k_seen_run_id = NULL, class_name = 'e2e_initial_raw_rifle',
    name = 'E2E Catalogue Evidence Rifle'
WHERE id = '0e2e0000-0000-4000-8000-000000009301'
  AND p4k_seen_run_id = '0e2e0000-0000-4000-8000-000000009342';
DELETE FROM p4k_import_run WHERE id = '0e2e0000-0000-4000-8000-000000009342';
