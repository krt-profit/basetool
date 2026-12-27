INSERT INTO app_user (id, version, created_at, updated_at, username, email, display_name, in_keycloak,
                      enabled_in_keycloak, join_date, approval_status, approved_at, rsi_handle)
VALUES ('5a4d0000-0000-4000-8000-000000000001', 0, now(), now(), 'sandbox-member',
        'sandbox-member@example.invalid', 'Sandbox Member', true, true, current_date, 'ACTIVE', now(),
        'Sandbox_Member'),
       ('5a4d0000-0000-4000-8000-000000000002', 0, now(), now(), 'sandbox-member-2',
        'sandbox-member-2@example.invalid', 'Sandbox Member 2', true, true, current_date, 'ACTIVE',
        now(), NULL),
       ('5a4d0000-0000-4000-8000-000000000003', 0, now(), now(), 'sandbox-admin',
        'sandbox-admin@example.invalid', 'Sandbox Admin', true, true, current_date, 'ACTIVE', now(),
        NULL),
       ('5a4d0000-0000-4000-8000-000000000004', 0, now(), now(), 'sandbox-logistician',
        'sandbox-logistician@example.invalid', 'Sandbox Logistician', true, true, current_date,
        'ACTIVE', now(), NULL)
ON CONFLICT (id) DO NOTHING;

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM (VALUES ('5a4d0000-0000-4000-8000-000000000001'::uuid, 'KRT_MEMBER'),
             ('5a4d0000-0000-4000-8000-000000000002'::uuid, 'KRT_MEMBER'),
             ('5a4d0000-0000-4000-8000-000000000003'::uuid, 'KRT_MEMBER'),
             ('5a4d0000-0000-4000-8000-000000000003'::uuid, 'ADMIN'),
             ('5a4d0000-0000-4000-8000-000000000004'::uuid, 'KRT_MEMBER')) AS u (id, code)
JOIN role r ON r.code = u.code
ON CONFLICT DO NOTHING;

INSERT INTO terms_acceptance (id, user_id, terms_version, accepted_at)
SELECT gen_random_uuid(), u.id, :'terms_version', now()
FROM app_user u
WHERE u.id IN ('5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000000002',
               '5a4d0000-0000-4000-8000-000000000003', '5a4d0000-0000-4000-8000-000000000004')
ON CONFLICT DO NOTHING;

INSERT INTO org_unit (id, version, created_at, updated_at, kind, name, shorthand, active, department)
VALUES ('5a4d0000-0000-4000-8000-000000000102', 0, now(), now(), 'BEREICH', 'Sandbox Profit',
        'SBXP', true, 'PROFIT')
ON CONFLICT DO NOTHING;

INSERT INTO org_unit (id, version, created_at, updated_at, kind, name, shorthand, description,
                      active, parent_org_unit_id)
VALUES ('5a4d0000-0000-4000-8000-000000000101', 0, now(), now(), 'SQUADRON', 'Sandbox Squadron',
        'SBX', 'The second squadron of the local exchange sandbox', true,
        (SELECT id FROM org_unit WHERE kind = 'BEREICH' AND department = 'PROFIT' AND active))
ON CONFLICT (id) DO UPDATE SET parent_org_unit_id = EXCLUDED.parent_org_unit_id
WHERE org_unit.parent_org_unit_id IS NULL AND EXCLUDED.parent_org_unit_id IS NOT NULL;

INSERT INTO org_unit_membership (user_id, org_unit_id, kind)
VALUES ('5a4d0000-0000-4000-8000-000000000001', '00000000-0000-0000-0000-000000000001', 'SQUADRON'),
       ('5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000000101', 'SQUADRON'),
       ('5a4d0000-0000-4000-8000-000000000002', '00000000-0000-0000-0000-000000000001', 'SQUADRON'),
       ('5a4d0000-0000-4000-8000-000000000003', '00000000-0000-0000-0000-000000000001', 'SQUADRON')
ON CONFLICT DO NOTHING;

INSERT INTO org_unit_membership (user_id, org_unit_id, kind, is_logistician)
VALUES ('5a4d0000-0000-4000-8000-000000000004', '00000000-0000-0000-0000-000000000001', 'SQUADRON',
        true)
ON CONFLICT DO NOTHING;

INSERT INTO app_user (id, version, created_at, updated_at, username, email, display_name, in_keycloak,
                      enabled_in_keycloak, join_date, approval_status, approved_at, rsi_handle)
SELECT format('5a4d0000-0000-4000-8000-0000000002%s', lpad(n::text, 2, '0'))::uuid, 0, now(), now(),
       format('sandbox-load-%s', lpad(n::text, 2, '0')),
       format('sandbox-load-%s@example.invalid', lpad(n::text, 2, '0')),
       format('Sandbox Load %s', lpad(n::text, 2, '0')), true, true, current_date, 'ACTIVE', now(), NULL
FROM generate_series(1, 16) AS n
ON CONFLICT (id) DO NOTHING;

INSERT INTO user_roles (user_id, role_id)
SELECT u.id, r.id
FROM app_user u
JOIN role r ON r.code = 'KRT_MEMBER'
WHERE u.username LIKE 'sandbox-load-%'
ON CONFLICT DO NOTHING;

INSERT INTO terms_acceptance (id, user_id, terms_version, accepted_at)
SELECT gen_random_uuid(), u.id, :'terms_version', now()
FROM app_user u
WHERE u.username LIKE 'sandbox-load-%'
ON CONFLICT DO NOTHING;

INSERT INTO org_unit_membership (user_id, org_unit_id, kind)
SELECT u.id, '00000000-0000-0000-0000-000000000001', 'SQUADRON'
FROM app_user u
WHERE u.username LIKE 'sandbox-load-%'
ON CONFLICT DO NOTHING;

INSERT INTO manufacturer (id, version, created_at, updated_at, name, abbreviation, hidden)
VALUES ('5a4d0000-0000-4000-8000-000000001001', 0, now(), now(), 'Sandbox Manufacturer', 'SBXM', false)
ON CONFLICT (id) DO NOTHING;

INSERT INTO city (id, version, created_at, updated_at, id_city, name, code, star_system_name,
                  planet_name, is_available, is_available_live, is_visible)
VALUES ('5a4d0000-0000-4000-8000-000000001101', 0, now(), now(), 990001, 'Sandbox City', 'SBXC',
        'Sandbox System', 'Sandbox Prime', true, true, true)
ON CONFLICT (id) DO NOTHING;

INSERT INTO space_station (id, version, created_at, updated_at, id_space_station, name, code,
                           star_system_name, is_available, is_available_live, is_visible,
                           has_refinery_terminal)
VALUES ('5a4d0000-0000-4000-8000-000000001102', 0, now(), now(), 990002, 'Sandbox Station', 'SBXS',
        'Sandbox System', true, true, true, true)
ON CONFLICT (id) DO NOTHING;

-- A storage place shares its id with the starmap object it stands for (REQ-P4K-115).
INSERT INTO starmap_object (id, p4k_uuid, class_name, name, visibility_override, version)
VALUES ('5a4d0000-0000-4000-8000-000000001201', '5a4d0000-0000-4000-8000-000000001291',
        'Sandbox_City', 'Sandbox City', 'VISIBLE', 0),
       ('5a4d0000-0000-4000-8000-000000001202', '5a4d0000-0000-4000-8000-000000001292',
        'Sandbox_Station', 'Sandbox Station', 'VISIBLE', 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO location (id, version, created_at, updated_at, name, description, city_id,
                      space_station_id, hidden)
VALUES ('5a4d0000-0000-4000-8000-000000001201', 0, now(), now(), 'Sandbox City Hangar',
        'A Lager location in Sandbox City', '5a4d0000-0000-4000-8000-000000001101', NULL, false),
       ('5a4d0000-0000-4000-8000-000000001202', 0, now(), now(), 'Sandbox Station Storage',
        'A Lager location on Sandbox Station', NULL, '5a4d0000-0000-4000-8000-000000001102', false)
ON CONFLICT (id) DO NOTHING;

INSERT INTO ship_type (id, version, created_at, updated_at, name, manufacturer_id, hidden, scu,
                       uex_vehicle_id, class_name, name_full, p4k_uuid)
VALUES ('5a4d0000-0000-4000-8000-000000001301', 0, now(), now(), 'Sandbox Hauler',
        '5a4d0000-0000-4000-8000-000000001001', false, 64, 990101, 'SBXM_Hauler',
        'Sandbox Manufacturer Hauler', '5a4d0000-0000-4000-8000-000000001391'),
       ('5a4d0000-0000-4000-8000-000000001302', 0, now(), now(), 'Sandbox Miner',
        '5a4d0000-0000-4000-8000-000000001001', false, 32, 990102, 'SBXM_Miner',
        'Sandbox Manufacturer Miner', '5a4d0000-0000-4000-8000-000000001392')
ON CONFLICT (id) DO UPDATE SET p4k_uuid = EXCLUDED.p4k_uuid;

-- A concept ship type without a P4K GUID, marked by the applied loaner matrix revision below as a
-- real apply marks it (REQ-HANGAR-032, REQ-P4K-081); its concept-ship override stays AUTOMATIC.
INSERT INTO ship_type (id, version, created_at, updated_at, name, manufacturer_id, hidden, scu,
                       uex_vehicle_id, class_name, name_full, concept_override,
                       loaner_matrix_grants)
VALUES ('5a4d0000-0000-4000-8000-000000001303', 0, now(), now(), 'Sandbox Concept Cruiser',
        '5a4d0000-0000-4000-8000-000000001001', false, 16, 990103, 'SBXM_Concept_Cruiser',
        'Sandbox Manufacturer Concept Cruiser', 'AUTOMATIC', true)
ON CONFLICT (id) DO UPDATE SET concept_override = EXCLUDED.concept_override,
                               loaner_matrix_grants = EXCLUDED.loaner_matrix_grants;

-- The concept type's RSI identity, whose store name resolves an Exchange rsiName (REQ-XCH-012,
-- REQ-P4K-087).
INSERT INTO ship_type_rsi_identity (id, ship_type_id, rsi_id, slug, store_name, source, created_at,
                                    updated_at)
VALUES ('5a4d0000-0000-4000-8000-000000001381', '5a4d0000-0000-4000-8000-000000001303', 990103,
        'Sandbox-Cruiser', 'Sandbox Cruiser', 'PLEDGE_DATASET', now(), now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO material (id, version, created_at, updated_at, name, type, quantity_type, code,
                      id_commodity, refined_material_id, is_raw, is_refined, is_visible, scwiki_key)
VALUES ('5a4d0000-0000-4000-8000-000000001402', 0, now(), now(), 'Sandbox Metal', 'REFINED', 'SCU',
        'SBXMET', NULL, NULL, 0, 1, true, 'sbx_metal'),
       ('5a4d0000-0000-4000-8000-000000001401', 0, now(), now(), 'Sandbox Ore (Raw)', 'RAW', 'SCU',
        'SBXORE', NULL, '5a4d0000-0000-4000-8000-000000001402', 1, 0, true, 'sbx_ore_raw'),
       ('5a4d0000-0000-4000-8000-000000001403', 0, now(), now(), 'Sandbox Trade Goods', 'NO_REFINE',
        'SCU', 'SBXTRD', 990201, NULL, 0, 0, true, 'sbx_trade_goods'),
       ('5a4d0000-0000-4000-8000-000000001404', 0, now(), now(), 'Sandbox Component', 'NO_REFINE',
        'PIECE', 'SBXCMP', NULL, NULL, 0, 0, true, 'sbx_component')
ON CONFLICT (id) DO NOTHING;

INSERT INTO game_item (id, name, manufacturer_id, kind, source_systems, class_name, uex_item_id)
VALUES ('5a4d0000-0000-4000-8000-000000001501', 'Sandbox Rifle',
        '5a4d0000-0000-4000-8000-000000001001', 'WEAPON', 'UEX_ONLY', 'sbxm_rifle_01', 990301),
       ('5a4d0000-0000-4000-8000-000000001502', 'Sandbox Helmet',
        '5a4d0000-0000-4000-8000-000000001001', 'ARMOR', 'UEX_ONLY', 'sbxm_helmet_01', 990302)
ON CONFLICT (id) DO NOTHING;

INSERT INTO blueprint (id, scwiki_uuid, scwiki_key, output_item_id, output_name, craft_time_seconds,
                       is_available_by_default, ingredient_count)
VALUES ('5a4d0000-0000-4000-8000-000000001601', '5a4d0000-0000-4000-8000-000000001611',
        'BP_CRAFT_SBXM_RIFLE_01', '5a4d0000-0000-4000-8000-000000001501', 'Sandbox Rifle', 120,
        false, 1),
       ('5a4d0000-0000-4000-8000-000000001602', '5a4d0000-0000-4000-8000-000000001612',
        'BP_CRAFT_SBXM_HELMET_01', '5a4d0000-0000-4000-8000-000000001502', 'Sandbox Helmet', 90,
        false, 1),
       ('5a4d0000-0000-4000-8000-000000001603', '5a4d0000-0000-4000-8000-000000001613',
        'BP_CRAFT_SBXM_KNIFE_01', NULL, 'Sandbox Knife', 30, true, 0),
       ('5a4d0000-0000-4000-8000-000000001631', '5a4d0000-0000-4000-8000-000000001641', NULL, NULL,
        'S-38 Magazine (20 cap)', 20, true, 0),
       ('5a4d0000-0000-4000-8000-000000001632', '5a4d0000-0000-4000-8000-000000001642', NULL, NULL,
        'P4-AR Magazine (40 cap)', 20, true, 0),
       ('5a4d0000-0000-4000-8000-000000001633', '5a4d0000-0000-4000-8000-000000001643', NULL, NULL,
        'Field Recon Suit Arms', 60, true, 0),
       ('5a4d0000-0000-4000-8000-000000001634', '5a4d0000-0000-4000-8000-000000001644', NULL, NULL,
        'Field Recon Suit Core', 60, true, 0),
       ('5a4d0000-0000-4000-8000-000000001635', '5a4d0000-0000-4000-8000-000000001645', NULL, NULL,
        'Field Recon Suit Helmet', 60, true, 0),
       ('5a4d0000-0000-4000-8000-000000001636', '5a4d0000-0000-4000-8000-000000001646', NULL, NULL,
        'Field Recon Suit Legs', 60, true, 0),
       ('5a4d0000-0000-4000-8000-000000001637', '5a4d0000-0000-4000-8000-000000001647', NULL, NULL,
        'S-38 Pistol', 60, true, 0),
       ('5a4d0000-0000-4000-8000-000000001638', '5a4d0000-0000-4000-8000-000000001648', NULL, NULL,
        'P4-AR Rifle', 90, true, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO blueprint_ingredient (id, blueprint_id, order_index, kind, material_id, quantity_scu,
                                  min_quality)
VALUES ('5a4d0000-0000-4000-8000-000000001621', '5a4d0000-0000-4000-8000-000000001601', 0,
        'RESOURCE', '5a4d0000-0000-4000-8000-000000001402', 0.5, 500),
       ('5a4d0000-0000-4000-8000-000000001622', '5a4d0000-0000-4000-8000-000000001602', 0,
        'RESOURCE', '5a4d0000-0000-4000-8000-000000001402', 0.2, NULL)
ON CONFLICT (id) DO NOTHING;

INSERT INTO personal_blueprint (id, owner_user_id, product_key, product_name, output_item_id,
                                acquired_at, note, source)
VALUES ('5a4d0000-0000-4000-8000-000000001801', '5a4d0000-0000-4000-8000-000000000001',
        'sandbox rifle', 'Sandbox Rifle', '5a4d0000-0000-4000-8000-000000001501', now(),
        'Seeded by the sandbox', 'MANUAL'),
       ('5a4d0000-0000-4000-8000-000000001802', '5a4d0000-0000-4000-8000-000000000001',
        'sandbox knife', 'Sandbox Knife', NULL, now(), NULL, 'LOG'),
       ('5a4d0000-0000-4000-8000-000000001803', '5a4d0000-0000-4000-8000-000000000002',
        'sandbox helmet', 'Sandbox Helmet', '5a4d0000-0000-4000-8000-000000001502', now(), NULL,
        'MANUAL')
ON CONFLICT DO NOTHING;

INSERT INTO inventory_item (id, version, created_at, updated_at, user_id, material_id, game_item_id,
                            location_id, quality, amount, personal, owning_org_unit_id, stolen)
VALUES ('5a4d0000-0000-4000-8000-000000001901', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000001402', NULL,
        '5a4d0000-0000-4000-8000-000000001201', 700, 12.5, true,
        '00000000-0000-0000-0000-000000000001', false),
       ('5a4d0000-0000-4000-8000-000000001902', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000001402', NULL,
        '5a4d0000-0000-4000-8000-000000001201', 700, 3, true,
        '5a4d0000-0000-4000-8000-000000000101', false),
       ('5a4d0000-0000-4000-8000-000000001903', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000001403', NULL,
        '5a4d0000-0000-4000-8000-000000001202', 0, 8, true, NULL, false),
       ('5a4d0000-0000-4000-8000-000000001904', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000001404', NULL,
        '5a4d0000-0000-4000-8000-000000001202', 0, 5, true, NULL, false),
       ('5a4d0000-0000-4000-8000-000000001905', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000001', NULL, '5a4d0000-0000-4000-8000-000000001501',
        '5a4d0000-0000-4000-8000-000000001201', NULL, 1, true,
        '5a4d0000-0000-4000-8000-000000000101', false),
       ('5a4d0000-0000-4000-8000-000000001906', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000001401', NULL,
        '5a4d0000-0000-4000-8000-000000001202', 350, 20, true, NULL, false),
       ('5a4d0000-0000-4000-8000-000000001907', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000001', '5a4d0000-0000-4000-8000-000000001401', NULL,
        '5a4d0000-0000-4000-8000-000000001202', 350, 10, false,
        '5a4d0000-0000-4000-8000-000000000101', false),
       ('5a4d0000-0000-4000-8000-000000001911', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000000002', '5a4d0000-0000-4000-8000-000000001402', NULL,
        '5a4d0000-0000-4000-8000-000000001201', 600, 4, true,
        '00000000-0000-0000-0000-000000000001', false)
ON CONFLICT (id) DO NOTHING;

INSERT INTO material_exchange_offer (id, inventory_item_id, owner_id, owning_org_unit_id, remark,
                                     status, released_at, version, created_at, updated_at,
                                     offered_amount, offer_kind)
VALUES ('5a4d0000-0000-4000-8000-000000002001', '5a4d0000-0000-4000-8000-000000001901',
        '5a4d0000-0000-4000-8000-000000000001', '00000000-0000-0000-0000-000000000001',
        'Seeded by the sandbox', 'ACTIVE', now(), 0, now(), now(), 5, 'MATERIAL')
ON CONFLICT DO NOTHING;

INSERT INTO ship (id, version, created_at, updated_at, name, ship_type_id, insurance, location_id,
                  fitted, owner_id, owning_org_unit_id)
VALUES ('5a4d0000-0000-4000-8000-000000002101', 0, now(), now(), 'SBX Hauler One',
        '5a4d0000-0000-4000-8000-000000001301', 'LTI', '5a4d0000-0000-4000-8000-000000001201', true,
        '5a4d0000-0000-4000-8000-000000000001', '00000000-0000-0000-0000-000000000001'),
       ('5a4d0000-0000-4000-8000-000000002102', 0, now(), now(), 'SBX Miner One',
        '5a4d0000-0000-4000-8000-000000001302', '120', NULL, false,
        '5a4d0000-0000-4000-8000-000000000001', '00000000-0000-0000-0000-000000000001'),
       ('5a4d0000-0000-4000-8000-000000002111', 0, now(), now(), 'SBX Hauler Two',
        '5a4d0000-0000-4000-8000-000000001301', 'LTI', '5a4d0000-0000-4000-8000-000000001202', false,
        '5a4d0000-0000-4000-8000-000000000002', '00000000-0000-0000-0000-000000000001')
ON CONFLICT (id) DO NOTHING;

INSERT INTO ship (id, version, created_at, updated_at, name, ship_type_id, insurance, location_id,
                  fitted, owner_id, owning_org_unit_id, origin)
VALUES ('5a4d0000-0000-4000-8000-000000002103', 0, now(), now(), 'SBX Concept Cruiser One',
        '5a4d0000-0000-4000-8000-000000001303', 'LTI', NULL, false,
        '5a4d0000-0000-4000-8000-000000000001', '00000000-0000-0000-0000-000000000001', 'PLEDGE')
ON CONFLICT (id) DO NOTHING;

-- The loaner family (REQ-XCH-029, REQ-XCH-058): a flight-ready loaner type and an applied loaner
-- matrix revision with one pair of the concept type and one row of the flight-ready Sandbox Hauler,
-- which grants nothing (REQ-HANGAR-032); sandbox-member holds the concept ship's loaner as the
-- reconciler keeps it, in the unit of its granting ship and with its granting type.
INSERT INTO ship_type (id, version, created_at, updated_at, name, manufacturer_id, hidden, scu,
                       uex_vehicle_id, class_name, name_full, p4k_uuid)
VALUES ('5a4d0000-0000-4000-8000-000000001304', 0, now(), now(), 'Sandbox Loaner Fighter',
        '5a4d0000-0000-4000-8000-000000001001', false, 8, 990104, 'SBXM_Loaner_Fighter',
        'Sandbox Manufacturer Loaner Fighter', '5a4d0000-0000-4000-8000-000000001394')
ON CONFLICT (id) DO UPDATE SET p4k_uuid = EXCLUDED.p4k_uuid;

INSERT INTO loaner_matrix_revision (id, version, first_read_at, last_read_at, article_updated_at,
                                    stamp, etag, content_hash, raw_body, row_count)
SELECT '5a4d0000-0000-4000-8000-000000002401', 0, now(), now(), now(), 'Sandbox revision', NULL,
       encode(sha256(convert_to(body.raw, 'UTF8')), 'hex'), body.raw, 2
FROM (VALUES ('<table><tbody><tr><td>Sandbox Concept Cruiser</td><td>Sandbox Loaner Fighter</td></tr>'
              || '<tr><td>Sandbox Hauler</td><td>Sandbox Loaner Fighter</td></tr></tbody></table>'))
         AS body (raw)
ON CONFLICT (id) DO NOTHING;

INSERT INTO loaner_matrix_row (id, revision_id, position, ship_text, marked)
VALUES ('5a4d0000-0000-4000-8000-000000002411', '5a4d0000-0000-4000-8000-000000002401', 0,
        'Sandbox Concept Cruiser', false),
       ('5a4d0000-0000-4000-8000-000000002412', '5a4d0000-0000-4000-8000-000000002401', 1,
        'Sandbox Hauler', false)
ON CONFLICT (id) DO NOTHING;

INSERT INTO loaner_matrix_row_loaner (row_id, position, loaner_text)
VALUES ('5a4d0000-0000-4000-8000-000000002411', 0, 'Sandbox Loaner Fighter'),
       ('5a4d0000-0000-4000-8000-000000002412', 0, 'Sandbox Loaner Fighter')
ON CONFLICT DO NOTHING;

INSERT INTO loaner_matrix_text (id, version, kind, text, resolution)
VALUES ('5a4d0000-0000-4000-8000-000000002421', 0, 'SHIP', 'Sandbox Concept Cruiser', 'CONFIRMED'),
       ('5a4d0000-0000-4000-8000-000000002422', 0, 'SHIP', 'Sandbox Hauler', 'CONFIRMED'),
       ('5a4d0000-0000-4000-8000-000000002423', 0, 'LOANER', 'Sandbox Loaner Fighter', 'CONFIRMED')
ON CONFLICT DO NOTHING;

INSERT INTO loaner_matrix_text_ship_type (text_id, ship_type_id)
VALUES ('5a4d0000-0000-4000-8000-000000002421', '5a4d0000-0000-4000-8000-000000001303'),
       ('5a4d0000-0000-4000-8000-000000002422', '5a4d0000-0000-4000-8000-000000001301'),
       ('5a4d0000-0000-4000-8000-000000002423', '5a4d0000-0000-4000-8000-000000001304')
ON CONFLICT DO NOTHING;

INSERT INTO loaner_matrix_application (id, revision_id, applied_at, mode)
VALUES ('5a4d0000-0000-4000-8000-000000002431', '5a4d0000-0000-4000-8000-000000002401', now(),
        'AUTOMATIC')
ON CONFLICT (id) DO NOTHING;

INSERT INTO ship (id, version, created_at, updated_at, ship_type_id, location_id, fitted, owner_id,
                  owning_org_unit_id, owning_org_unit_version, origin, origin_locked,
                  loaner_granting_types)
VALUES ('5a4d0000-0000-4000-8000-000000002104', 0, now(), now(),
        '5a4d0000-0000-4000-8000-000000001304', NULL, false, '5a4d0000-0000-4000-8000-000000000001',
        '00000000-0000-0000-0000-000000000001', 0, 'LOANER', false,
        '{5a4d0000-0000-4000-8000-000000001303}')
ON CONFLICT DO NOTHING;

-- The loadout family (REQ-XCH-029, REQ-LXCH-003): two gun slots on Sandbox Hauler, two guns, one of
-- them hidden, and an active loadout on SBX Hauler One that sets both.
UPDATE ship_type
SET item_port_tags = '{}', required_item_tags = '{}'
WHERE id = '5a4d0000-0000-4000-8000-000000001301';

INSERT INTO ship_type_loadout_port (id, ship_type_id, parent_id, position, name, min_size, max_size,
                                    types, flags, port_tags, required_tags, game_item_id)
VALUES ('5a4d0000-0000-4000-8000-000000002501', '5a4d0000-0000-4000-8000-000000001301', NULL, 0,
        'hardpoint_weapon_left', 2, 2, ARRAY['WeaponGun'], '{}', '{}', '{}', NULL),
       ('5a4d0000-0000-4000-8000-000000002502', '5a4d0000-0000-4000-8000-000000001301', NULL, 1,
        'hardpoint_weapon_right', 2, 2, ARRAY['WeaponGun'], '{}', '{}', '{}', NULL)
ON CONFLICT DO NOTHING;

INSERT INTO game_item (id, version, name, manufacturer_id, kind, source_systems, p4k_type, p4k_size,
                       p4k_hidden_at)
VALUES ('5a4d0000-0000-4000-8000-000000002511', 0, 'Sandbox Repeater',
        '5a4d0000-0000-4000-8000-000000001001', 'GENERIC', 'P4K', 'WeaponGun', 2, NULL),
       ('5a4d0000-0000-4000-8000-000000002512', 0, 'Sandbox Retired Cannon',
        '5a4d0000-0000-4000-8000-000000001001', 'GENERIC', 'P4K', 'WeaponGun', 2, now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO game_item_tags (game_item_id, tags, required_tags)
VALUES ('5a4d0000-0000-4000-8000-000000002511', '{}', '{}'),
       ('5a4d0000-0000-4000-8000-000000002512', '{}', '{}')
ON CONFLICT DO NOTHING;

INSERT INTO ship_loadout (id, ship_id, place, name)
VALUES ('5a4d0000-0000-4000-8000-000000002521', '5a4d0000-0000-4000-8000-000000002101', 1,
        'Sandbox Escort')
ON CONFLICT DO NOTHING;

INSERT INTO ship_loadout_entry (id, loadout_id, slot_path, item_id, acquisition)
VALUES ('5a4d0000-0000-4000-8000-000000002531', '5a4d0000-0000-4000-8000-000000002521',
        'hardpoint_weapon_left', '5a4d0000-0000-4000-8000-000000002511', 'LOOTED'),
       ('5a4d0000-0000-4000-8000-000000002532', '5a4d0000-0000-4000-8000-000000002521',
        'hardpoint_weapon_right', '5a4d0000-0000-4000-8000-000000002512', 'PLEDGE')
ON CONFLICT DO NOTHING;

INSERT INTO ship_active_loadout (ship_id, loadout_id, marked_at)
VALUES ('5a4d0000-0000-4000-8000-000000002101', '5a4d0000-0000-4000-8000-000000002521', now())
ON CONFLICT DO NOTHING;

INSERT INTO job_order (id, handle, priority, created_at, updated_at, version, status,
                       requesting_org_unit_id, responsible_org_unit_id, comment, type)
VALUES ('5a4d0000-0000-4000-8000-000000002201', NULL, 2, now(), now(), 0, 'OPEN',
        '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001',
        'Sandbox material order', 'MATERIAL'),
       ('5a4d0000-0000-4000-8000-000000002202', NULL, 2, now(), now(), 0, 'OPEN',
        '00000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-000000000001',
        'Sandbox item order', 'ITEM'),
       ('5a4d0000-0000-4000-8000-000000002203', NULL, 3, now(), now(), 0, 'IN_PROGRESS',
        '5a4d0000-0000-4000-8000-000000000101', '5a4d0000-0000-4000-8000-000000000101',
        'Sandbox squadron ore order', 'MATERIAL')
ON CONFLICT (id) DO NOTHING;

INSERT INTO job_order_material (id, job_order_id, material_id, quality_tier_id, amount,
                                created_at, updated_at, version)
VALUES ('5a4d0000-0000-4000-8000-000000002211', '5a4d0000-0000-4000-8000-000000002201',
        '5a4d0000-0000-4000-8000-000000001402', '6b1f2e0a-3c1d-4f5e-9a10-000000000650', 30, now(), now(),
        0),
       ('5a4d0000-0000-4000-8000-000000002212', '5a4d0000-0000-4000-8000-000000002201',
        '5a4d0000-0000-4000-8000-000000001403', '6b1f2e0a-3c1d-4f5e-9a10-000000000000', 10, now(), now(),
        0),
       ('5a4d0000-0000-4000-8000-000000002213', '5a4d0000-0000-4000-8000-000000002203',
        '5a4d0000-0000-4000-8000-000000001401', '6b1f2e0a-3c1d-4f5e-9a10-000000000650', 50, now(), now(),
        0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO job_order_item (id, job_order_id, game_item_id, blueprint_id, amount, created_at,
                            updated_at, version)
VALUES ('5a4d0000-0000-4000-8000-000000002221', '5a4d0000-0000-4000-8000-000000002202',
        '5a4d0000-0000-4000-8000-000000001501', '5a4d0000-0000-4000-8000-000000001601', 2, now(),
        now(), 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO job_order_item_material (id, job_order_item_id, material_id, required_quantity,
                                     quality_tier_id, created_at, updated_at, version)
VALUES ('5a4d0000-0000-4000-8000-000000002231', '5a4d0000-0000-4000-8000-000000002221',
        '5a4d0000-0000-4000-8000-000000001402', 1, '6b1f2e0a-3c1d-4f5e-9a10-000000000650', now(), now(),
        0),
       ('5a4d0000-0000-4000-8000-000000002232', '5a4d0000-0000-4000-8000-000000002221',
        '5a4d0000-0000-4000-8000-000000001404', 4, '6b1f2e0a-3c1d-4f5e-9a10-000000000000', now(), now(),
        0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO job_order (id, handle, priority, created_at, updated_at, version, status,
                       requesting_org_unit_id, responsible_org_unit_id,
                       original_profit_org_unit_id, comment, type, lifecycle_version)
SELECT '5a4d0000-0000-4000-8000-000000002204', 'Sandbox_Logistician', 4,
       now() - INTERVAL '3 days', now() - INTERVAL '1 day', 0, 'IN_PROGRESS',
       '00000000-0000-0000-0000-000000000001', p.id, p.id, 'Fuel for the sandbox convoy', 'AUEC', 1
FROM org_unit p
WHERE p.kind = 'BEREICH' AND p.department = 'PROFIT' AND p.active
ON CONFLICT (id) DO NOTHING;

-- Closed a day before the seed runs; every run moves the closing instant of the still-closed order
-- again, so it lies inside the 7-day window of the job-order read after every seed (REQ-OXCH-003).
INSERT INTO job_order (id, handle, priority, created_at, updated_at, version, status,
                       requesting_org_unit_id, responsible_org_unit_id,
                       original_profit_org_unit_id, comment, type, lifecycle_version, closed_at)
SELECT '5a4d0000-0000-4000-8000-000000002205', 'Sandbox_Logistician', NULL,
       now() - INTERVAL '4 days', now() - INTERVAL '1 day', 0, 'CANCELLED',
       '00000000-0000-0000-0000-000000000001', p.id, p.id, 'Ordered twice by mistake', 'AUEC', 1,
       now() - INTERVAL '1 day'
FROM org_unit p
WHERE p.kind = 'BEREICH' AND p.department = 'PROFIT' AND p.active
ON CONFLICT (id) DO UPDATE SET closed_at = EXCLUDED.closed_at
WHERE job_order.closed_at IS NOT NULL;

INSERT INTO job_order_money_target (order_id, amount, version)
VALUES ('5a4d0000-0000-4000-8000-000000002204', 250000, 0),
       ('5a4d0000-0000-4000-8000-000000002205', 50000, 0)
ON CONFLICT (order_id) DO NOTHING;

INSERT INTO job_order_money_holder (id, order_id, user_id, revision)
VALUES ('5a4d0000-0000-4000-8000-000000002241', '5a4d0000-0000-4000-8000-000000002204',
        '5a4d0000-0000-4000-8000-000000000001', 2)
ON CONFLICT (id) DO NOTHING;

INSERT INTO job_order_money_recipient (id, order_id, user_id, active)
VALUES ('5a4d0000-0000-4000-8000-000000002242', '5a4d0000-0000-4000-8000-000000002204',
        '5a4d0000-0000-4000-8000-000000000004', true)
ON CONFLICT (id) DO NOTHING;

INSERT INTO job_order_money_operation (id, order_id, operation_id, holder_id, actor_id,
                                       selection_kind, bank_handling, amount, recorded_at, kind,
                                       recipient_id, new_provision, fee_rate, fee)
VALUES ('5a4d0000-0000-4000-8000-000000002243', '5a4d0000-0000-4000-8000-000000002204',
        '5a4d0000-0000-4000-8000-000000002245', '5a4d0000-0000-4000-8000-000000002241',
        '5a4d0000-0000-4000-8000-000000000001', 'SELF', false, 150000, now() - INTERVAL '2 days',
        'PROVISION', NULL, NULL, NULL, NULL),
       ('5a4d0000-0000-4000-8000-000000002244', '5a4d0000-0000-4000-8000-000000002204',
        '5a4d0000-0000-4000-8000-000000002246', '5a4d0000-0000-4000-8000-000000002241',
        '5a4d0000-0000-4000-8000-000000000001', 'EXISTING', false, 100000, now() - INTERVAL '1 day',
        'HANDOVER', '5a4d0000-0000-4000-8000-000000002242', 0, 0, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO job_order_assignees (id, job_order_id, user_id, note, version, created_at, updated_at)
VALUES ('5a4d0000-0000-4000-8000-000000002251', '5a4d0000-0000-4000-8000-000000002204',
        '5a4d0000-0000-4000-8000-000000000001', 'Collecting the rest from the next mining run', 0,
        now(), now())
ON CONFLICT DO NOTHING;

INSERT INTO exchange_client (id, client_id, display_name, status, contact_url, created_at, version)
VALUES ('5a4d0000-0000-4000-8000-000000002301', 'sandbox-client', 'Sandbox Client', 'ACTIVE',
        'https://example.invalid/sandbox-client', now(), 0),
       ('5a4d0000-0000-4000-8000-000000002302', 'sandbox-suspended-client',
        'Suspended Example Client', 'SUSPENDED', 'https://example.invalid/suspended-client', now(), 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO exchange_client_capability (exchange_client_id, capability)
SELECT '5a4d0000-0000-4000-8000-000000002301'::uuid, c.capability
FROM (VALUES ('exchange.connect'), ('exchange.blueprints.read'), ('exchange.blueprints.write'),
             ('exchange.stock.read'), ('exchange.stock.write'), ('exchange.hangar.read'),
             ('exchange.hangar.write'), ('exchange.demand.read'), ('exchange.demand.details'), ('exchange.orgunits.read'),
             ('exchange.orgstock.read'), ('exchange.orgstock.details'),
             ('exchange.orgstock.write'), ('exchange.refinery.read'), ('exchange.refinery.write'),
             ('exchange.refinery.store'), ('exchange.drafts.blueprints'),
             ('exchange.drafts.refinery'), ('exchange.bank.read'), ('exchange.bank.request'),
             ('exchange.bank.queue'), ('exchange.patch.read'), ('exchange.patch.write'),
             ('exchange.joborders.read'), ('exchange.joborders.write'),
             ('exchange.catalog.manufacturers.read'), ('exchange.catalog.items.read'),
             ('exchange.catalog.blueprints.read'), ('exchange.catalog.commodities.read'),
             ('exchange.catalog.contracts.read'), ('exchange.catalog.factions.read'),
             ('exchange.catalog.ships.read'), ('exchange.catalog.loadouts.read'),
             ('exchange.catalog.starmap.read'), ('exchange.catalog.shops.read'),
             ('exchange.traderoutes.plan'), ('exchange.traderoutes.read'),
             ('exchange.traderoutes.write'), ('exchange.traderoutes.fly'),
             ('exchange.stopratings.read'), ('exchange.stopratings.write'),
             ('exchange.loadouts.read'), ('exchange.loadouts.write'),
             ('exchange.loadouts.notes'), ('exchange.loadouts.share')) AS c (capability)
UNION ALL
SELECT '5a4d0000-0000-4000-8000-000000002302'::uuid, c.capability
FROM (VALUES ('exchange.connect'), ('exchange.blueprints.read')) AS c (capability)
ON CONFLICT DO NOTHING;

UPDATE exchange_settings
SET enabled = true, updated_at = now(), version = version + 1
WHERE id = 1 AND NOT enabled;

UPDATE exchange_settings
SET bank_enabled = true, bank_updated_at = now(), bank_version = bank_version + 1
WHERE id = 1 AND NOT bank_enabled;

UPDATE exchange_settings
SET job_orders_enabled = true, job_orders_updated_at = now(),
    job_orders_version = job_orders_version + 1
WHERE id = 1 AND NOT job_orders_enabled;

UPDATE exchange_settings
SET job_order_writes_enabled = true, job_order_writes_updated_at = now(),
    job_order_writes_version = job_order_writes_version + 1
WHERE id = 1 AND NOT job_order_writes_enabled;

UPDATE system_setting
SET setting_value = 'true', version = version + 1
WHERE setting_key = 'traderoutes.enabled' AND setting_value <> 'true';
