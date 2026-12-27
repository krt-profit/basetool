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

INSERT INTO terminal (id, version, created_at, updated_at, name, type, is_available_live,
                      star_system_name, hidden, starmap_object_id)
VALUES ('0e2e0000-0000-4000-8000-000000009101', 0, now(), now(), 'E2E Starmap Exchange',
        'commodity', true, 'E2E Starmap System', false, '0e2e0000-0000-4000-8000-000000009003')
ON CONFLICT (id) DO NOTHING;

INSERT INTO material (id, version, created_at, updated_at, id_commodity, name, type,
                      quantity_type, is_raw, is_refined, is_visible, source_systems)
VALUES ('0e2e0000-0000-4000-8000-000000009201', 0, now(), now(), 900901, 'E2E Starmap Ware',
        'REFINED', 'SCU', 0, 1, true, 'UEX_ONLY')
ON CONFLICT (id) DO NOTHING;

INSERT INTO material_price (id, version, created_at, updated_at, material_id, terminal_id,
                            price_buy, price_sell, inventory_grade_buy, inventory_grade_sell,
                            date_modified)
VALUES ('0e2e0000-0000-4000-8000-000000009301', 0, now(), now(),
        '0e2e0000-0000-4000-8000-000000009201', '0e2e0000-0000-4000-8000-000000009101',
        4321, 5432, 4, 4, now())
ON CONFLICT (id) DO NOTHING;

-- Two shops of one name without items, which the map folds into one row (REQ-MAP-018).
INSERT INTO shop (id, shop_key, p4k_uuid, registry_name, starmap_object_id)
VALUES ('0e2e0000-0000-4000-8000-000000009401', 'e2estarmap,resupply,1',
        '0e2e0000-0000-4000-8000-0000000094a1', 'SCShop_E2E_Resupply',
        '0e2e0000-0000-4000-8000-000000009003'),
       ('0e2e0000-0000-4000-8000-000000009402', 'e2estarmap,resupply,2',
        '0e2e0000-0000-4000-8000-0000000094a2', 'SCShop_E2E_Resupply',
        '0e2e0000-0000-4000-8000-000000009003')
ON CONFLICT (id) DO NOTHING;
