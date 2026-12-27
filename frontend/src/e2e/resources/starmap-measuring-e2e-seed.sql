INSERT INTO starmap_object (id, p4k_uuid, class_name, type, name, star_system, hide_in_starmap,
                            position_x, position_y, position_z, body_radius, version)
VALUES ('0e2e0000-0000-4000-8000-000000009104', '0e2e0000-0000-4000-8000-0000000091a4',
        'E2E_Measuring_Star', 'Star', 'E2E Measuring Star', 'E2E Measuring System', false,
        0, 0, 0, 696000000, 0),
       ('0e2e0000-0000-4000-8000-000000009101', '0e2e0000-0000-4000-8000-0000000091a1',
        'E2E_Measuring_West', 'Outpost', 'E2E Measuring West', 'E2E Measuring System', false,
        10000000000, 0, 0, NULL, 0),
       ('0e2e0000-0000-4000-8000-000000009102', '0e2e0000-0000-4000-8000-0000000091a2',
        'E2E_Measuring_East', 'Outpost', 'E2E Measuring East', 'E2E Measuring System', false,
        15000000000, 0, 0, NULL, 0),
       ('0e2e0000-0000-4000-8000-000000009103', '0e2e0000-0000-4000-8000-0000000091a3',
        'E2E_Measuring_North', 'Outpost', 'E2E Measuring North', 'E2E Measuring System', false,
        15000000000, 2000000000, 0, NULL, 0),
       ('0e2e0000-0000-4000-8000-000000009105', '0e2e0000-0000-4000-8000-0000000091a5',
        'E2E_Measuring_Planet', 'Planet', 'E2E Measuring Planet', 'E2E Measuring System', false,
        0, 20000000000, 0, 1000000, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO star_system (id, version, created_at, updated_at, name, is_available_live,
                         starmap_object_id)
VALUES ('0e2e0000-0000-4000-8000-000000009100', 0, now(), now(), 'E2E Measuring System', true, NULL)
ON CONFLICT (id) DO NOTHING;

INSERT INTO game_item (id, name, kind, source_systems, class_name, p4k_uuid, wiki_type, size_class)
VALUES ('0e2e0000-0000-4000-8000-000000009110', 'E2E Measuring Drive', 'VEHICLE_ITEM', 'UEX_ONLY',
        'e2e_measuring_drive', '0e2e0000-0000-4000-8000-0000000091b0', 'QuantumDrive', 1)
ON CONFLICT (id) DO NOTHING;

INSERT INTO game_item_stat (id, game_item_id, property, base_value, source)
VALUES ('0e2e0000-0000-4000-8000-000000009111', '0e2e0000-0000-4000-8000-000000009110',
        'QUANTUM_SPEED', 200000000, 'P4K')
ON CONFLICT (id) DO NOTHING;

INSERT INTO game_item_fact (id, game_item_id, fact, fact_value, p4k_value_origin)
VALUES ('0e2e0000-0000-4000-8000-000000009112', '0e2e0000-0000-4000-8000-000000009110',
        'QUANTUM_ENGAGE_SPEED', 100000, 'UNENCRYPTED'),
       ('0e2e0000-0000-4000-8000-000000009113', '0e2e0000-0000-4000-8000-000000009110',
        'QUANTUM_STAGE_ONE_ACCEL_RATE', 5000000, 'UNENCRYPTED'),
       ('0e2e0000-0000-4000-8000-000000009114', '0e2e0000-0000-4000-8000-000000009110',
        'QUANTUM_STAGE_TWO_ACCEL_RATE', 20000000, 'UNENCRYPTED'),
       ('0e2e0000-0000-4000-8000-000000009115', '0e2e0000-0000-4000-8000-000000009110',
        'QUANTUM_SPOOL_UP_TIME', 4, 'UNENCRYPTED'),
       ('0e2e0000-0000-4000-8000-000000009116', '0e2e0000-0000-4000-8000-000000009110',
        'QUANTUM_COOLDOWN_TIME', 8, 'UNENCRYPTED')
ON CONFLICT (id) DO NOTHING;

INSERT INTO ship_type (id, version, created_at, updated_at, name, hidden, p4k_uuid)
VALUES ('0e2e0000-0000-4000-8000-000000009120', 0, now(), now(), 'E2E Measuring Ship', false,
        '0e2e0000-0000-4000-8000-0000000091c0')
ON CONFLICT (id) DO NOTHING;

INSERT INTO ship_type_loadout_port (id, ship_type_id, position, name, min_size, max_size, types,
                                    flags, required_tags, port_tags, source, game_item_id)
VALUES ('0e2e0000-0000-4000-8000-000000009121', '0e2e0000-0000-4000-8000-000000009120', 0,
        'hardpoint_quantum_drive', 1, 1, '{QuantumDrive}', '{}', '{}', '{}', 'LOADOUT',
        '0e2e0000-0000-4000-8000-000000009110')
ON CONFLICT (id) DO NOTHING;

INSERT INTO shop (id, shop_key, p4k_uuid, registry_name, starmap_object_id)
VALUES ('0e2e0000-0000-4000-8000-000000009130', 'e2emeasuring,outfitter,1',
        '0e2e0000-0000-4000-8000-0000000091d0', 'SCShop_E2E_Outfitter',
        '0e2e0000-0000-4000-8000-000000009101')
ON CONFLICT (id) DO NOTHING;
