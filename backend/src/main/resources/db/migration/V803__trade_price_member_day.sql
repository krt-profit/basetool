-- The lowest and highest price members entered in their flights, per price row, side and UTC day, kept
-- for 30 days (REQ-TRADE-199). No row tells who entered a price, how many did or when on the day.
CREATE TABLE trade_price_member_day (
    material_price_id UUID       NOT NULL,
    side              VARCHAR(4) NOT NULL,
    day               DATE       NOT NULL,
    lowest            NUMERIC    NOT NULL,
    highest           NUMERIC    NOT NULL,
    CONSTRAINT pk_trade_price_member_day PRIMARY KEY (material_price_id, side, day),
    CONSTRAINT fk_trade_price_member_day_price
        FOREIGN KEY (material_price_id) REFERENCES material_price (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_price_member_day_side CHECK (side IN ('BUY', 'SELL')),
    CONSTRAINT ck_trade_price_member_day_prices CHECK (lowest > 0 AND lowest <= highest)
);

CREATE INDEX ix_trade_price_member_day_day ON trade_price_member_day (day);
