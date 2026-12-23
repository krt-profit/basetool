-- REQ-LOADOUT-023: whether a patch change clears the active marks set before its live time, and the
-- notice to each member who lost one (REQ-LOADOUT-047).

ALTER TABLE patch_change
    ADD COLUMN reset_active_loadouts BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN patch_change.reset_active_loadouts IS
    'Whether the trigger cleared the active loadout marks set before the live time (REQ-LOADOUT-023).';

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000602', 'LOADOUT_ACTIVE_CLEARED_BY_PATCH', 'LOADOUT_ACTIVE_CLEARED_BY_PATCH', 'Default: tell a member that a patch change cleared the active loadout of their ships (REQ-LOADOUT-047).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000602', 'EVENT_RECIPIENT');
