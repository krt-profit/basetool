ALTER TABLE exchange_journal DROP CONSTRAINT IF EXISTS ck_exchange_journal_resource;

ALTER TABLE exchange_journal ADD CONSTRAINT ck_exchange_journal_resource
    CHECK (resource IN ('BLUEPRINT', 'STOCK', 'SHIP', 'ORG_STOCK', 'REFINERY_ORDER', 'LOANER',
        'LOADOUT'));

ALTER TABLE exchange_journal DROP CONSTRAINT IF EXISTS ck_exchange_journal_action;

ALTER TABLE exchange_journal ADD CONSTRAINT ck_exchange_journal_action
    CHECK (action IN ('BLUEPRINT_ADD', 'BLUEPRINT_REMOVE', 'STOCK_SET_QUANTITY', 'STOCK_SHARE',
        'STOCK_UNSHARE', 'SHIP_LINK', 'SHIP_UPSERT', 'SHIP_REMOVE', 'ORG_STOCK_BOOK_IN',
        'ORG_STOCK_BOOK_OUT', 'ORG_STOCK_SELL', 'ORG_STOCK_MOVE_LOCATION', 'ORG_STOCK_MOVE_HOLDER',
        'ORG_STOCK_MOVE_POOL', 'ORG_STOCK_NOTE', 'ORG_STOCK_STOLEN', 'ORG_STOCK_EARMARK_ADD',
        'ORG_STOCK_EARMARK_CHANGE', 'ORG_STOCK_EARMARK_REMOVE', 'REFINERY_CREATE',
        'REFINERY_UPDATE', 'REFINERY_GOOD_ADD', 'REFINERY_GOOD_UPDATE', 'REFINERY_GOOD_REMOVE',
        'REFINERY_CANCEL', 'REFINERY_DELETE', 'REFINERY_PICKUP', 'LOANER_UPDATE', 'LOANER_HIDE',
        'LOANER_SHOW', 'LOADOUT_LINK', 'LOADOUT_CREATE', 'LOADOUT_UPDATE', 'LOADOUT_SLOTS',
        'LOADOUT_ACTIVATE', 'LOADOUT_DELETE'));

ALTER TABLE exchange_bulk_undo_run DROP CONSTRAINT IF EXISTS ck_exchange_bulk_undo_run_resource;

ALTER TABLE exchange_bulk_undo_run ADD CONSTRAINT ck_exchange_bulk_undo_run_resource
    CHECK (resource IS NULL
        OR resource IN ('BLUEPRINT', 'STOCK', 'SHIP', 'ORG_STOCK', 'REFINERY_ORDER', 'LOANER',
            'LOADOUT'));

ALTER TABLE exchange_bulk_undo_skip DROP CONSTRAINT IF EXISTS ck_exchange_bulk_undo_skip_resource;

ALTER TABLE exchange_bulk_undo_skip ADD CONSTRAINT ck_exchange_bulk_undo_skip_resource
    CHECK (resource IS NULL
        OR resource IN ('BLUEPRINT', 'STOCK', 'SHIP', 'ORG_STOCK', 'REFINERY_ORDER', 'LOANER',
            'LOADOUT'));
