INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000070', 'HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN', 'HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN', 'Default: tell a member that an admin hid or showed several of their loaners (REQ-HANGAR-008).', TRUE, TRUE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000070', 'EVENT_RECIPIENT');
