-- REQ-LOADOUT-041, REQ-LOADOUT-047: the first open report on a share tells the administrators, and a
-- share an administrator ended tells its owner.

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000618', 'LOADOUT_SHARE_REPORTED', 'LOADOUT_SHARE_REPORTED', 'Default: tell the admins that a shared loadout was reported (REQ-LOADOUT-041).', TRUE, FALSE),
       ('62200000-0000-0000-0001-000000000618', 'LOADOUT_SHARE_ENDED_BY_ADMIN', 'LOADOUT_SHARE_ENDED_BY_ADMIN', 'Default: tell a member that an administrator ended the share of their loadout (REQ-LOADOUT-041).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind, role_code)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000618', 'ROLE', 'ADMIN'),
       (gen_random_uuid(), '62200000-0000-0000-0001-000000000618', 'EVENT_RECIPIENT', NULL);
