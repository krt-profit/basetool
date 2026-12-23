-- REQ-LOADOUT-002, REQ-LOADOUT-015: which loadout of a hangar ship is active. One row per ship, so a
-- ship never has two; mark_version is the ship's own counter of the mark. The composite foreign key
-- keeps the mark on a loadout of the same ship and clears it with the loadout. marked_at counts only
-- while loadout_id is set.

ALTER TABLE ship_loadout ADD CONSTRAINT uq_ship_loadout_id_ship UNIQUE (id, ship_id);

CREATE TABLE ship_active_loadout (
    ship_id      UUID                     PRIMARY KEY,
    loadout_id   UUID,
    marked_at    TIMESTAMP WITH TIME ZONE,
    mark_version BIGINT                   NOT NULL DEFAULT 0,
    version      BIGINT                   NOT NULL DEFAULT 0,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT fk_ship_active_loadout_ship
        FOREIGN KEY (ship_id) REFERENCES ship (id) ON DELETE CASCADE,
    CONSTRAINT fk_ship_active_loadout_loadout
        FOREIGN KEY (loadout_id, ship_id) REFERENCES ship_loadout (id, ship_id)
        ON DELETE SET NULL (loadout_id),
    CONSTRAINT ck_ship_active_loadout_marked_at CHECK (loadout_id IS NULL OR marked_at IS NOT NULL)
);

CREATE INDEX ix_ship_active_loadout_loadout ON ship_active_loadout (loadout_id, ship_id);

COMMENT ON TABLE ship_active_loadout IS
    'The loadout a member says is fitted in a hangar ship, none or one per ship (REQ-LOADOUT-002).';
COMMENT ON COLUMN ship_active_loadout.marked_at IS
    'When the member marked the loadout active, compared with a patch change''s live time.';
COMMENT ON COLUMN ship_active_loadout.mark_version IS
    'Counter of the mark, raised by every change of it and echoed by the client.';
