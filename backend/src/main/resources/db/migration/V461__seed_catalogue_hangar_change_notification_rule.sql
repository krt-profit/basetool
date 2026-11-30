INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000067', 'HANGAR_CHANGED_BY_CATALOGUE', 'HANGAR_CHANGED_BY_CATALOGUE', 'Default: tell a member that the ship catalogue made ship types they hold concept ships or flight ready (REQ-HANGAR-030).', TRUE, TRUE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000067', 'EVENT_RECIPIENT');
