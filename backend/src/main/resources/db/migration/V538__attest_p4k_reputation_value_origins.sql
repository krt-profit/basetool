-- REQ-P4K-114: the reputation records, the perk lists and the game factions carry the origins the
-- P4K import attested for their values (REQ-P4K-085); a list entry carries its own origin. A row
-- without an attestation reads as encrypted until the next import attests it.

ALTER TABLE reputation_standing
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_reputation_standing_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE reputation_scope
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_reputation_scope_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE reputation_context
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_reputation_context_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE faction_reputation
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_faction_reputation_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE reputation_perk_list
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_reputation_perk_list_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE game_faction
    ADD COLUMN p4k_value_origins JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD CONSTRAINT ck_game_faction_p4k_value_origins_object
        CHECK (jsonb_typeof(p4k_value_origins) = 'object');

ALTER TABLE reputation_perk
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_reputation_perk_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));

ALTER TABLE game_faction_friendly_fire
    ADD COLUMN p4k_value_origin VARCHAR(16),
    ADD CONSTRAINT ck_game_faction_friendly_fire_p4k_value_origin
        CHECK (p4k_value_origin IN ('UNENCRYPTED', 'ENCRYPTED'));
