-- REQ-LOADOUT-022, REQ-LOADOUT-047: the notice to a member whose loadouts a P4K import made stale.

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000608', 'LOADOUT_STALE_AFTER_IMPORT', 'LOADOUT_STALE_AFTER_IMPORT', 'Default: tell a member once how many of their loadouts a P4K import made stale (REQ-LOADOUT-022).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000608', 'EVENT_RECIPIENT');
