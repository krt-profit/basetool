-- REQ-LOADOUT-036, REQ-LOADOUT-047: an administrator who deleted a member's loadout tells the member.

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000621', 'LOADOUT_DELETED_BY_ADMIN', 'LOADOUT_DELETED_BY_ADMIN', 'Default: tell a member that an administrator deleted one of their loadouts (REQ-LOADOUT-036).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind, role_code)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000621', 'EVENT_RECIPIENT', NULL);
