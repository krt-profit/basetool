-- REQ-LOADOUT-042, REQ-LOADOUT-047: the notices to a member an administrator bans from sharing.

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000615', 'SHARING_BAN_SET', 'SHARING_BAN_SET', 'Default: tell a member that an administrator banned them from sharing by code (REQ-LOADOUT-042).', TRUE, FALSE),
       ('62200000-0000-0000-0001-000000000615', 'SHARING_BAN_LIFTED', 'SHARING_BAN_LIFTED', 'Default: tell a member that an administrator lifted their sharing ban (REQ-LOADOUT-042).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000615', 'EVENT_RECIPIENT'),
       (gen_random_uuid(), '62200000-0000-0000-0001-000000000615', 'EVENT_RECIPIENT');
