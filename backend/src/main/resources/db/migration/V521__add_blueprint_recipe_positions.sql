-- REQ-P4K-027: the position of a recipe slot's and a modifier's cost in the P4K tier, the key a
-- crafting quality belongs to. All four columns are set together or not at all; a row the SC Wiki
-- wrote has none. The option path holds zero-based indices from the root cost down.
ALTER TABLE blueprint_requirement_group
    ADD COLUMN recipe_tier_index  INTEGER,
    ADD COLUMN recipe_root        VARCHAR(16),
    ADD COLUMN recipe_root_index  INTEGER,
    ADD COLUMN recipe_option_path INTEGER[],
    ADD CONSTRAINT chk_blueprint_requirement_group_recipe_root
        CHECK (recipe_root IN ('MANDATORY', 'OPTIONAL')),
    ADD CONSTRAINT chk_blueprint_requirement_group_recipe_position
        CHECK ((recipe_root IS NULL
                    AND recipe_tier_index IS NULL
                    AND recipe_root_index IS NULL
                    AND recipe_option_path IS NULL)
            OR (recipe_root IS NOT NULL
                    AND recipe_tier_index >= 0
                    AND recipe_option_path IS NOT NULL
                    AND (recipe_root = 'OPTIONAL') = (recipe_root_index IS NOT NULL)
                    AND (recipe_root_index IS NULL OR recipe_root_index >= 0)));

ALTER TABLE blueprint_requirement_modifier
    ADD COLUMN recipe_tier_index  INTEGER,
    ADD COLUMN recipe_root        VARCHAR(16),
    ADD COLUMN recipe_root_index  INTEGER,
    ADD COLUMN recipe_option_path INTEGER[],
    ADD CONSTRAINT chk_blueprint_requirement_modifier_recipe_root
        CHECK (recipe_root IN ('MANDATORY', 'OPTIONAL')),
    ADD CONSTRAINT chk_blueprint_requirement_modifier_recipe_position
        CHECK ((recipe_root IS NULL
                    AND recipe_tier_index IS NULL
                    AND recipe_root_index IS NULL
                    AND recipe_option_path IS NULL)
            OR (recipe_root IS NOT NULL
                    AND recipe_tier_index >= 0
                    AND recipe_option_path IS NOT NULL
                    AND (recipe_root = 'OPTIONAL') = (recipe_root_index IS NOT NULL)
                    AND (recipe_root_index IS NULL OR recipe_root_index >= 0)));
