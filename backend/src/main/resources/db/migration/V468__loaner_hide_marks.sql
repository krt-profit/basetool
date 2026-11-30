-- REQ-HANGAR-044: a member's mark that hides their loaner of one ship type; it outlives the
-- loaner and is the only source of the mark.
CREATE TABLE hangar_loaner_hidden (
    owner_id     UUID                     NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    ship_type_id UUID                     NOT NULL REFERENCES ship_type (id) ON DELETE CASCADE,
    hidden_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (owner_id, ship_type_id)
);

CREATE INDEX idx_hangar_loaner_hidden_ship_type ON hangar_loaner_hidden (ship_type_id);

INSERT INTO notification_rule
    (id, event_type, notification_type, description, enabled, exclude_actor)
VALUES ('62200000-0000-0000-0000-000000000070', 'HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN', 'HANGAR_LOANERS_VISIBILITY_CHANGED_BY_ADMIN', 'Default: tell a member that an admin hid or showed several of their loaners (REQ-HANGAR-008).', TRUE, TRUE);

INSERT INTO notification_rule_selector
    (id, rule_id, kind)
VALUES (gen_random_uuid(), '62200000-0000-0000-0000-000000000070', 'EVENT_RECIPIENT');
