-- REQ-LXCH-008: a ship the client created stays because it holds a loadout or note of the member's own,
-- and a ship has no active loadout because the earlier one is gone.
ALTER TABLE exchange_bulk_undo_skip DROP CONSTRAINT ck_exchange_bulk_undo_skip_reason;

ALTER TABLE exchange_bulk_undo_skip ADD CONSTRAINT ck_exchange_bulk_undo_skip_reason
    CHECK (reason IN ('CHANGED_AFTERWARDS', 'GONE', 'FAILED', 'STOCK_BOOKED', 'HOLDS_OWN_LOADOUTS',
        'ACTIVE_LOADOUT_GONE'));
