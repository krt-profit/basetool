INSERT INTO starmap_object (id, p4k_uuid, class_name, type, name, star_system, hide_in_starmap,
                            position_x, position_y, position_z, body_radius, version)
VALUES ('0e2e0000-0000-4000-8000-000000009001', '0e2e0000-0000-4000-8000-0000000090a1',
        'E2E_Starmap_Star', 'Star', 'E2E Starmap Star', 'E2E Starmap System', false,
        0, 0, 0, 696000000, 0),
       ('0e2e0000-0000-4000-8000-000000009002', '0e2e0000-0000-4000-8000-0000000090a2',
        'E2E_Starmap_Planet', 'Planet', 'E2E Starmap Planet', 'E2E Starmap System', false,
        12850000000, 0, 0, 1000000, 0),
       ('0e2e0000-0000-4000-8000-000000009003', '0e2e0000-0000-4000-8000-0000000090a3',
        'E2E_Starmap_Outpost', 'Outpost', 'E2E Starmap Outpost', 'E2E Starmap System', false,
        12850700000, 0, 700000, NULL, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO star_system (id, version, created_at, updated_at, name, is_available_live,
                         starmap_object_id)
VALUES ('0e2e0000-0000-4000-8000-000000009000', 0, now(), now(), 'E2E Starmap System', true, NULL)
ON CONFLICT (id) DO NOTHING;
