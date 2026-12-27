INSERT INTO starmap_object (id, p4k_uuid, class_name, type, name, star_system, hide_in_starmap,
                            position_x, position_y, position_z, body_radius, version)
VALUES ('0e2e0000-0000-4000-8000-000000009204', '0e2e0000-0000-4000-8000-0000000092a4',
        'E2E_Trade_Star', 'Star', 'E2E Trade Star', 'E2E Trade System', false,
        0, 0, 0, 696000000, 0),
       ('0e2e0000-0000-4000-8000-000000009201', '0e2e0000-0000-4000-8000-0000000092a1',
        'E2E_Trade_Mine', 'Outpost', 'E2E Trade Mine', 'E2E Trade System', false,
        10000000000, 0, 0, NULL, 0),
       ('0e2e0000-0000-4000-8000-000000009202', '0e2e0000-0000-4000-8000-0000000092a2',
        'E2E_Trade_Market', 'Outpost', 'E2E Trade Market', 'E2E Trade System', false,
        15000000000, 0, 0, NULL, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO star_system (id, version, created_at, updated_at, name, is_available_live,
                         id_system, starmap_object_id)
VALUES ('0e2e0000-0000-4000-8000-000000009200', 0, now(), now(), 'E2E Trade System', true,
        9200, NULL)
ON CONFLICT (id) DO NOTHING;

INSERT INTO outpost (id, version, created_at, updated_at, name, star_system_name,
                     is_available_live, starmap_object_id)
VALUES ('0e2e0000-0000-4000-8000-000000009211', 0, now(), now(), 'E2E Trade Mine',
        'E2E Trade System', true, '0e2e0000-0000-4000-8000-000000009201'),
       ('0e2e0000-0000-4000-8000-000000009212', 0, now(), now(), 'E2E Trade Market',
        'E2E Trade System', true, '0e2e0000-0000-4000-8000-000000009202')
ON CONFLICT (id) DO NOTHING;

INSERT INTO terminal (id, version, created_at, updated_at, name, type, star_system_name,
                      outpost_name, is_available_live, is_visible, is_auto_load)
VALUES ('0e2e0000-0000-4000-8000-000000009221', 0, now(), now(), 'E2E Trade Mine', 'commodity',
        'E2E Trade System', 'E2E Trade Mine', true, true, true),
       ('0e2e0000-0000-4000-8000-000000009222', 0, now(), now(), 'E2E Trade Market', 'commodity',
        'E2E Trade System', 'E2E Trade Market', true, true, true)
ON CONFLICT (id) DO NOTHING;

INSERT INTO material (id, version, created_at, updated_at, name, type, quantity_type,
                      is_manual_raw_material, is_job_order, is_visible, source_systems)
VALUES ('0e2e0000-0000-4000-8000-000000009231', 0, now(), now(), 'E2E Trade Goods', 'REFINED',
        'SCU', false, false, true, 'UEX_ONLY')
ON CONFLICT (id) DO NOTHING;

INSERT INTO material_price (id, version, created_at, updated_at, material_id, terminal_id,
                            price_buy, price_sell, scu_buy, scu_sell, date_modified)
VALUES ('0e2e0000-0000-4000-8000-000000009241', 0, now(), now(),
        '0e2e0000-0000-4000-8000-000000009231', '0e2e0000-0000-4000-8000-000000009221',
        10, NULL, 500, NULL, now()),
       ('0e2e0000-0000-4000-8000-000000009242', 0, now(), now(),
        '0e2e0000-0000-4000-8000-000000009231', '0e2e0000-0000-4000-8000-000000009222',
        NULL, 25, NULL, 500, now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO ship_type (id, version, created_at, updated_at, name, hidden, p4k_uuid, scu, is_cargo,
                       vehicle_kind, is_quantum_capable)
VALUES ('0e2e0000-0000-4000-8000-000000009250', 0, now(), now(), 'E2E Trade Hauler', false,
        '0e2e0000-0000-4000-8000-0000000092c0', 100, true, 'SPACESHIP', true)
ON CONFLICT (id) DO NOTHING;