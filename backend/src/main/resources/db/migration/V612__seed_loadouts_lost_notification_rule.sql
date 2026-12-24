-- REQ-LOADOUT-047, REQ-LOADOUT-055: the notice to a member whose ships took loadouts along.

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000612', 'HANGAR_LOADOUTS_LOST', 'HANGAR_LOADOUTS_LOST', 'Default: tell a member which ships took loadouts along when they did not remove them themself (REQ-LOADOUT-055).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000612', 'EVENT_RECIPIENT');
