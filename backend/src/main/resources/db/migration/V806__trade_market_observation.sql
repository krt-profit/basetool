CREATE TABLE trade_market_observation (
    material_price_id     UUID        NOT NULL,
    observation_id        BIGINT      GENERATED ALWAYS AS IDENTITY,
    terminal_id           UUID        NOT NULL,
    material_id           UUID        NOT NULL,
    first_seen_at         TIMESTAMPTZ NOT NULL,
    reported_at           TIMESTAMPTZ,
    live_since            TIMESTAMPTZ,
    game_version_since    TIMESTAMPTZ,
    scu_buy               BIGINT,
    scu_sell              BIGINT,
    scu_sell_stock        BIGINT,
    scu_buy_avg           BIGINT,
    scu_sell_avg          BIGINT,
    scu_sell_stock_avg    BIGINT,
    inventory_grade_buy   INTEGER,
    inventory_grade_sell  INTEGER,
    price_buy             NUMERIC,
    price_sell            NUMERIC,
    price_buy_avg         NUMERIC,
    price_sell_avg        NUMERIC,
    live_version          TEXT,
    game_version          VARCHAR(32),
    container_sizes       INTEGER[],
    CONSTRAINT pk_trade_market_observation PRIMARY KEY (material_price_id, observation_id),
    CONSTRAINT fk_trade_market_observation_price
        FOREIGN KEY (material_price_id) REFERENCES material_price (id) ON DELETE CASCADE,
    CONSTRAINT ck_trade_market_observation_live
        CHECK ((live_version IS NULL) = (live_since IS NULL)),
    CONSTRAINT ck_trade_market_observation_buy CHECK (inventory_grade_buy BETWEEN 0 AND 7),
    CONSTRAINT ck_trade_market_observation_sell CHECK (inventory_grade_sell BETWEEN 0 AND 7)
);

CREATE INDEX ix_trade_market_observation_received ON trade_market_observation (first_seen_at);
