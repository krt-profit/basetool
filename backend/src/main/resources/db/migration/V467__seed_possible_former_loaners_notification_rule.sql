INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000069', 'HANGAR_POSSIBLE_FORMER_LOANERS', 'HANGAR_POSSIBLE_FORMER_LOANERS', 'Default: tell a member who newly holds loaners of types they own import-locked ships of that those ships are probably former loaners (REQ-HANGAR-043).', TRUE, FALSE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000069', 'EVENT_RECIPIENT');
