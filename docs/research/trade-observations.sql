BEGIN READ ONLY;
SET LOCAL TIME ZONE 'UTC';
SELECT row_to_json(quote)
FROM (
    SELECT terminal_id, material_id, observation_id, first_seen_at, reported_at,
           live_version, live_since, game_version,
           price_buy, price_buy_avg, scu_buy, inventory_grade_buy,
           price_sell, price_sell_avg, scu_sell, inventory_grade_sell
    FROM trade_market_observation
    WHERE first_seen_at >= CURRENT_TIMESTAMP - INTERVAL '30 days'
    ORDER BY terminal_id, material_id, first_seen_at, observation_id
) AS quote;
ROLLBACK;
