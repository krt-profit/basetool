-- What a stored route earns with the safety margin of its request (REQ-TRADE-200). A route stored
-- without one was planned at the expected prices.

ALTER TABLE trade_route_saved
    ADD COLUMN cautious_profit          NUMERIC,
    ADD COLUMN cautious_profit_per_hour NUMERIC;
UPDATE trade_route_saved SET cautious_profit = profit, cautious_profit_per_hour = profit_per_hour;
ALTER TABLE trade_route_saved ALTER COLUMN cautious_profit SET NOT NULL;

ALTER TABLE trade_route_shared
    ADD COLUMN cautious_profit          NUMERIC,
    ADD COLUMN cautious_profit_per_hour NUMERIC;
UPDATE trade_route_shared SET cautious_profit = profit, cautious_profit_per_hour = profit_per_hour;
ALTER TABLE trade_route_shared ALTER COLUMN cautious_profit SET NOT NULL;

ALTER TABLE trade_route_unit
    ADD COLUMN cautious_profit          NUMERIC,
    ADD COLUMN cautious_profit_per_hour NUMERIC;
UPDATE trade_route_unit SET cautious_profit = profit, cautious_profit_per_hour = profit_per_hour;
ALTER TABLE trade_route_unit ALTER COLUMN cautious_profit SET NOT NULL;

ALTER TABLE trade_route_mission
    ADD COLUMN cautious_profit          NUMERIC,
    ADD COLUMN cautious_profit_per_hour NUMERIC;
UPDATE trade_route_mission SET cautious_profit = profit, cautious_profit_per_hour = profit_per_hour;
ALTER TABLE trade_route_mission ALTER COLUMN cautious_profit SET NOT NULL;
