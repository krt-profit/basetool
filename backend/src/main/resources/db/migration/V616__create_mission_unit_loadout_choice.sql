-- REQ-MISSION-040: the loadout the owner of a unit's ship chose for the mission. The row belongs to the
-- unit and keeps its counter when the choice is taken back; it counts only while the unit carries ship_id.

CREATE TABLE mission_unit_loadout_choice (
    mission_unit_id UUID                     PRIMARY KEY,
    ship_id         UUID,
    loadout_id      UUID,
    choice_version  BIGINT                   NOT NULL DEFAULT 0,
    version         BIGINT                   NOT NULL DEFAULT 0,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT fk_mission_unit_loadout_choice_unit
        FOREIGN KEY (mission_unit_id) REFERENCES mission_unit (id) ON DELETE CASCADE,
    CONSTRAINT fk_mission_unit_loadout_choice_ship
        FOREIGN KEY (ship_id) REFERENCES ship (id) ON DELETE CASCADE,
    CONSTRAINT fk_mission_unit_loadout_choice_loadout
        FOREIGN KEY (loadout_id, ship_id) REFERENCES ship_loadout (id, ship_id)
        ON DELETE SET NULL (loadout_id),
    CONSTRAINT ck_mission_unit_loadout_choice_ship CHECK (loadout_id IS NULL OR ship_id IS NOT NULL)
);

CREATE INDEX ix_mission_unit_loadout_choice_loadout ON mission_unit_loadout_choice (loadout_id, ship_id);
CREATE INDEX ix_mission_unit_loadout_choice_ship ON mission_unit_loadout_choice (ship_id);

COMMENT ON TABLE mission_unit_loadout_choice IS
    'The loadout the owner of a mission unit''s ship chose for the mission (REQ-MISSION-040).';
COMMENT ON COLUMN mission_unit_loadout_choice.choice_version IS
    'Counter of the choice, raised by every change of it and echoed by the client.';
