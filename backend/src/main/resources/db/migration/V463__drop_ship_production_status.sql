ALTER TABLE ship DROP CONSTRAINT IF EXISTS ck_ship_production_status;

ALTER TABLE ship DROP COLUMN IF EXISTS production_status;
