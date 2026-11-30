-- REQ-HANGAR-044: a member's mark that hides their loaner of one ship type; it outlives the
-- loaner and is the only source of the mark.
CREATE TABLE hangar_loaner_hidden (
    owner_id     UUID                     NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    ship_type_id UUID                     NOT NULL REFERENCES ship_type (id) ON DELETE CASCADE,
    hidden_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (owner_id, ship_type_id)
);

CREATE INDEX idx_hangar_loaner_hidden_ship_type ON hangar_loaner_hidden (ship_type_id);
