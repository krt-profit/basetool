-- REQ-LCALC-011, REQ-LOADOUT-047: a value that became disputed tells the administrators.

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000620', 'LOADOUT_VALUE_DISPUTED', 'LOADOUT_VALUE_DISPUTED', 'Default: tell the admins that three members reported the same value of the loadout calculator (REQ-LCALC-011).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind, role_code)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000620', 'ROLE', 'ADMIN');
