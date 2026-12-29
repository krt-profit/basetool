-- Every report of a commodity price the hourly UEX sync saw, kept for 30 days (REQ-TRADE-199).
CREATE TABLE trade_price_report (
    material_price_id UUID        NOT NULL,
    reported_at       TIMESTAMPTZ NOT NULL,
    price_buy         NUMERIC,
    price_sell        NUMERIC,
    CONSTRAINT pk_trade_price_report PRIMARY KEY (material_price_id, reported_at),
    CONSTRAINT fk_trade_price_report_price
        FOREIGN KEY (material_price_id) REFERENCES material_price (id) ON DELETE CASCADE
);

CREATE INDEX ix_trade_price_report_reported_at ON trade_price_report (reported_at);
