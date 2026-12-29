-- UEX's lowest and highest price of the last month per side, in aUEC per SCU, and the game version of
-- the row's last report with the time of its first report known here (REQ-TRADE-198).
ALTER TABLE material_price
    ADD COLUMN range_buy_low      NUMERIC,
    ADD COLUMN range_buy_high     NUMERIC,
    ADD COLUMN range_sell_low     NUMERIC,
    ADD COLUMN range_sell_high    NUMERIC,
    ADD COLUMN game_version       VARCHAR(32),
    ADD COLUMN game_version_since TIMESTAMPTZ,
    ADD CONSTRAINT ck_material_price_range_buy
        CHECK (num_nonnulls(range_buy_low, range_buy_high) IN (0, 2) AND range_buy_low <= range_buy_high),
    ADD CONSTRAINT ck_material_price_range_sell
        CHECK (num_nonnulls(range_sell_low, range_sell_high) IN (0, 2) AND range_sell_low <= range_sell_high);
