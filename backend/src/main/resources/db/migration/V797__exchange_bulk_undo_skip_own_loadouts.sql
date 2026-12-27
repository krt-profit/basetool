-- REQ-LXCH-008: a ship the client created stays because it holds a loadout or note of the member's own,
-- a ship has no active loadout because the earlier one is gone, and a restored loadout is not active
-- again because someone else moved the mark. REQ-XCH-034: a member stays for a later run because
-- something of theirs stayed locked.
ALTER TABLE exchange_bulk_undo_skip DROP CONSTRAINT ck_exchange_bulk_undo_skip_reason;

ALTER TABLE exchange_bulk_undo_skip ADD CONSTRAINT ck_exchange_bulk_undo_skip_reason
    CHECK (reason IN ('CHANGED_AFTERWARDS', 'GONE', 'FAILED', 'STOCK_BOOKED', 'HOLDS_OWN_LOADOUTS',
        'ACTIVE_LOADOUT_GONE', 'ACTIVE_LOADOUT_CHANGED', 'BUSY'));
