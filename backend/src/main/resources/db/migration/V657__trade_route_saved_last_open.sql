ALTER TABLE trade_route_saved
    ADD COLUMN last_open VARCHAR(20) NOT NULL DEFAULT 'COMPUTABLE',
    ADD CONSTRAINT ck_trade_route_saved_last_open
        CHECK (last_open IN ('COMPUTABLE', 'SHIP_AS_TYPE', 'NOT_COMPUTABLE'));

COMMENT ON COLUMN trade_route_saved.last_open IS
    'How much of the route still stood when it was last opened (REQ-TRADE-107).';
