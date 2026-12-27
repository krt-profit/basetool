INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000071', 'MISSION_ROUTE_PLAN_CHANGED', 'MISSION_ROUTE_PLAN_CHANGED', 'Default: tell the registered participants of a mission route''s fleet that the route''s plan changed (REQ-TRADE-176).', TRUE, TRUE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000071', 'EVENT_RECIPIENTS');
