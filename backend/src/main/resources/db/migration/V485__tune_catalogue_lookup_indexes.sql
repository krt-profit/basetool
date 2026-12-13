CREATE INDEX idx_game_item_uex_game_version_seen
    ON game_item (uex_game_version_seen)
    WHERE uex_game_version_seen IS NOT NULL;

CREATE INDEX idx_game_item_stat_source_item ON game_item_stat (source, game_item_id);

CREATE INDEX idx_game_item_name_lower ON game_item (lower(name));

-- Each key below leads a primary key, unique constraint or wider index of the same table.
DROP INDEX IF EXISTS idx_user_roles_user_id;
DROP INDEX IF EXISTS idx_mission_owning_org_unit_id;
DROP INDEX IF EXISTS idx_mission_managers_mission;
DROP INDEX IF EXISTS idx_mission_crew_participant_id;
DROP INDEX IF EXISTS idx_mission_crew_job_types_crew_id;
DROP INDEX IF EXISTS idx_inventory_item_material_id;
DROP INDEX IF EXISTS idx_inv_job_order_alloc_item;
DROP INDEX IF EXISTS idx_inv_mission_alloc_item;
DROP INDEX IF EXISTS idx_inv_donation_alloc_item;
DROP INDEX IF EXISTS idx_personal_inventory_item_owner;
DROP INDEX IF EXISTS idx_personal_blueprint_owner;
DROP INDEX IF EXISTS idx_operation_payout_status_operation;
DROP INDEX IF EXISTS idx_job_order_money_commitment_order;
DROP INDEX IF EXISTS idx_job_order_money_commitment_change_commitment;

-- No query reads through these: no predicate matches their expression, or the table is tiny.
DROP INDEX IF EXISTS idx_game_item_classification;
DROP INDEX IF EXISTS idx_material_name_trgm;
DROP INDEX IF EXISTS idx_blueprint_produced_item_guid;
DROP INDEX IF EXISTS idx_material_exchange_offer_item_name;
DROP INDEX IF EXISTS idx_material_exchange_request_item_name;
DROP INDEX IF EXISTS idx_org_unit_kind;
