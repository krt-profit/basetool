-- A concept ship type and its flight-ready loaner, paired by an applied loaner matrix revision whose
-- texts are confirmed, with the concept mark an apply sets (REQ-HANGAR-015, REQ-HANGAR-032).
INSERT INTO ship_type (id, version, created_at, updated_at, name, manufacturer_id, hidden, p4k_uuid,
                       loaner_matrix_grants)
VALUES ('44444444-4444-4444-4444-444444444461', 0, now(), now(), 'E2E Matrix Carrier',
        '33333333-3333-3333-3333-333333333333', false, NULL, true)
ON CONFLICT (id) DO UPDATE SET p4k_uuid = EXCLUDED.p4k_uuid,
                               loaner_matrix_grants = EXCLUDED.loaner_matrix_grants;

INSERT INTO ship_type (id, version, created_at, updated_at, name, manufacturer_id, hidden, p4k_uuid)
VALUES ('44444444-4444-4444-4444-444444444462', 0, now(), now(), 'E2E Matrix Runabout',
        '33333333-3333-3333-3333-333333333333', false, '44444444-4444-4444-4444-4444444445b2')
ON CONFLICT (id) DO UPDATE SET p4k_uuid = EXCLUDED.p4k_uuid;

INSERT INTO loaner_matrix_revision (id, version, first_read_at, last_read_at, article_updated_at,
                                    stamp, etag, content_hash, raw_body, row_count)
SELECT '0e2e0000-0000-4000-8000-000000009601', 0, now(), now(), now(), 'E2E revision', NULL,
       encode(sha256(convert_to(body.raw, 'UTF8')), 'hex'), body.raw, 1
FROM (VALUES ('<table><tbody><tr><td>E2E Matrix Carrier</td><td>E2E Matrix Runabout</td></tr>'
              || '</tbody></table>'))
         AS body (raw)
ON CONFLICT (id) DO NOTHING;

INSERT INTO loaner_matrix_row (id, revision_id, position, ship_text, marked)
VALUES ('0e2e0000-0000-4000-8000-000000009611', '0e2e0000-0000-4000-8000-000000009601', 0,
        'E2E Matrix Carrier', false)
ON CONFLICT (id) DO NOTHING;

INSERT INTO loaner_matrix_row_loaner (row_id, position, loaner_text)
VALUES ('0e2e0000-0000-4000-8000-000000009611', 0, 'E2E Matrix Runabout')
ON CONFLICT DO NOTHING;

INSERT INTO loaner_matrix_text (id, version, kind, text, resolution)
VALUES ('0e2e0000-0000-4000-8000-000000009621', 0, 'SHIP', 'E2E Matrix Carrier', 'CONFIRMED'),
       ('0e2e0000-0000-4000-8000-000000009622', 0, 'LOANER', 'E2E Matrix Runabout', 'CONFIRMED')
ON CONFLICT DO NOTHING;

INSERT INTO loaner_matrix_text_ship_type (text_id, ship_type_id)
VALUES ('0e2e0000-0000-4000-8000-000000009621', '44444444-4444-4444-4444-444444444461'),
       ('0e2e0000-0000-4000-8000-000000009622', '44444444-4444-4444-4444-444444444462')
ON CONFLICT DO NOTHING;

INSERT INTO loaner_matrix_application (id, revision_id, applied_at, mode)
VALUES ('0e2e0000-0000-4000-8000-000000009631', '0e2e0000-0000-4000-8000-000000009601', now(),
        'AUTOMATIC')
ON CONFLICT (id) DO NOTHING;
