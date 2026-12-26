ALTER TABLE trade_route_saved
    ADD COLUMN snapshot_at TIMESTAMP WITH TIME ZONE;

UPDATE trade_route_saved SET snapshot_at = last_opened_at;

ALTER TABLE trade_route_saved
    ALTER COLUMN snapshot_at SET NOT NULL;

COMMENT ON COLUMN trade_route_saved.snapshot_at IS 'When the snapshot was stored (REQ-TRADE-193).';
