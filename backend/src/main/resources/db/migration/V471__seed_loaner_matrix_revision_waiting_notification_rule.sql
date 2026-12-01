INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000068', 'LOANER_MATRIX_REVISION_WAITING', 'LOANER_MATRIX_REVISION_WAITING', 'Default: tell the admins that a loaner matrix revision waits for text confirmations or for an admin to apply it past the half-rows threshold (REQ-HANGAR-033).', TRUE, TRUE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind, role_code)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000068', 'ROLE', 'ADMIN');
