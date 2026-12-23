-- UEX's inventory grade 0-7 per side replaces the Booleans that were true only for grade 1
-- (REQ-TRADE-003). A false covered every other grade, so it becomes unknown until the next sync.
ALTER TABLE material_price
    ALTER COLUMN status_buy  TYPE INTEGER USING CASE WHEN status_buy  THEN 1 END,
    ALTER COLUMN status_sell TYPE INTEGER USING CASE WHEN status_sell THEN 1 END;

ALTER TABLE material_price RENAME COLUMN status_buy TO inventory_grade_buy;
ALTER TABLE material_price RENAME COLUMN status_sell TO inventory_grade_sell;

ALTER TABLE material_price
    ADD CONSTRAINT ck_material_price_inventory_grade_buy
        CHECK (inventory_grade_buy BETWEEN 0 AND 7),
    ADD CONSTRAINT ck_material_price_inventory_grade_sell
        CHECK (inventory_grade_sell BETWEEN 0 AND 7);
