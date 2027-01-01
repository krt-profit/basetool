/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.platform.api.PersonMentionSource;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * The catalogue's part of the person search: the columns of the synced and curated catalogue that
 * can name a person, and those left out (REQ-SEC-060).
 */
@Component
public class CatalogueMentionSource implements PersonMentionSource {

  @Override
  public @NotNull List<Target> targets() {
    return List.of(
        new Target("LOCATION", "location", "description", "id", null),
        new Target("LOCATION", "location", "name", "id", null),
        new Target("MATERIAL", "material_external_alias", "created_by", "id", null),
        new Target("MATERIAL", "material_external_alias", "note", "id", null),
        new Target("CATALOGUE_CORRECTION", "p4k_correction", "reason_de", "id", null),
        new Target("CATALOGUE_CORRECTION", "p4k_correction", "reason_en", "id", null),
        new Target("CATALOGUE_CORRECTION", "p4k_correction", "evidence_url", "id", null),
        new Target(
            "CATALOGUE_CORRECTION",
            "p4k_correction_reason_history",
            "reason_de",
            "correction_id",
            null),
        new Target(
            "CATALOGUE_CORRECTION",
            "p4k_correction_reason_history",
            "reason_en",
            "correction_id",
            null),
        new Target(
            "CATALOGUE_CORRECTION",
            "p4k_correction_reason_history",
            "evidence_url",
            "correction_id",
            null),
        new Target("CATALOGUE_CORRECTION", "p4k_scmdb_disable", "reason", "id", null));
  }

  @Override
  public @NotNull Set<String> exemptColumns() {
    return Set.of(
        "blueprint_dismantle_return.wiki_name_snapshot",
        "blueprint_ingredient.kind",
        "blueprint_ingredient.wiki_name_snapshot",
        "blueprint_requirement_group.group_key",
        "blueprint_requirement_group.kind",
        "blueprint_requirement_group.name",
        "blueprint_requirement_group.recipe_root",
        "blueprint_requirement_modifier.better_when",
        "blueprint_requirement_modifier.label",
        "blueprint_requirement_modifier.property_key",
        "blueprint_requirement_modifier.recipe_root",
        "blueprint_requirement_modifier.value_kind",
        "blueprint_requirement_modifier.value_range_type",
        "blueprint_summary_property.better_when",
        "blueprint_summary_property.label",
        "blueprint_summary_property.property_key",
        "external_sync_report.aggregate",
        "external_sync_report.detail",
        "external_sync_report.event_type",
        "external_sync_report.external_name",
        "external_sync_report.source_system",
        "external_sync_run.aggregate",
        "external_sync_run.game_version",
        "external_sync_run.source_system",
        "external_sync_run.status",
        "external_sync_run.sweep_outcome",
        "frequency_type.created_by",
        "frequency_type.description",
        "frequency_type.name",
        "frequency_type.updated_by",
        "job_type.archetype",
        "job_type.description",
        "job_type.name",
        "material_category.class_name",
        "material_category.name",
        "material_category.name_de",
        "material_external_alias.external_code",
        "material_external_alias.external_key",
        "material_external_alias.external_name",
        "material_external_alias.source_system",
        "material_price.game_version",
        // Both version labels come from the public UEX feed.
        "trade_market_observation.game_version",
        "trade_market_observation.live_version",
        "trade_price_member_day.side",
        "p4k_import_job.error_message",
        "p4k_import_job.failure_reason",
        "p4k_import_job.kind",
        "p4k_import_job.result_json",
        "p4k_import_job.source_filename",
        "p4k_import_job.status",
        "p4k_correction.corrected_value",
        "p4k_correction.field_path",
        "p4k_correction.kind",
        "p4k_correction.last_seen_raw_value",
        "p4k_correction.placement_path",
        "p4k_correction.raw_value",
        "p4k_correction.source",
        "p4k_scmdb_disable.expected_value",
        "p4k_scmdb_disable.field_path",
        "p4k_scmdb_disable.kind",
        "quality_tier.code",
        "quality_tier.label_de",
        "quality_tier.label_en");
  }

  @Override
  public @NotNull Set<String> exemptButMayHoldNames() {
    return Set.of(
        "p4k_import_job.error_message",
        "p4k_import_job.result_json",
        "p4k_import_job.source_filename");
  }

  @Override
  public @NotNull Set<String> exemptTables() {
    return Set.of(
        "blueprint",
        "blueprint_category",
        "blueprint_former_name",
        "blueprint_pool",
        "blueprint_pool_reward_source",
        "blueprint_pool_slot",
        "cargo_loading_rule",
        "city",
        "faction",
        "faction_reputation",
        "faction_reputation_ally",
        "faction_reputation_earned_scope",
        "faction_reputation_enemy",
        "faction_reputation_perk_list",
        "game_contract",
        "game_contract_blueprint_reward",
        "game_contract_fixed_reward",
        "game_contract_offer_place",
        "game_contract_pickup_place",
        "game_contract_reputation_gain",
        "game_contract_scenario",
        "game_contract_scenario_tier",
        "game_contract_standing_requirement",
        "game_faction",
        "game_faction_ally",
        "game_faction_enemy",
        "game_faction_friendly_fire",
        "game_item",
        "game_item_cargo_grid",
        "game_item_default_mount",
        "game_item_fact",
        "game_item_flight_controller",
        "game_item_fuel_capacity",
        "game_item_loadout_digest",
        "game_item_loadout_port",
        "game_item_mining_laser",
        "game_item_missile",
        "game_item_pilot_control",
        "game_item_port",
        "game_item_price",
        "game_item_redirect",
        "game_item_resource_output",
        "game_item_signature",
        "game_item_stat",
        "game_item_tags",
        "game_item_unstated_draw",
        "game_item_weapon_mode",
        "jump_point_edge",
        "jurisdiction",
        "loaner_matrix_application",
        "loaner_matrix_revision",
        "loaner_matrix_row",
        "loaner_matrix_row_loaner",
        "loaner_matrix_text",
        "loaner_pair_override",
        "loadout_factory_part",
        "manufacturer",
        "manufacturer_p4k_alias",
        "manufacturer_scwiki_identity",
        "material",
        "moon",
        "orbit",
        "orbit_distance",
        "outpost",
        "p4k_import_change",
        "p4k_import_run",
        "p4k_import_run_kind",
        "p4k_review_case",
        "p4k_scmdb_state",
        "planet",
        "poi",
        "refining_method",
        "reputation_context",
        "reputation_context_scope",
        "reputation_perk",
        "reputation_perk_list",
        "reputation_scope",
        "reputation_scope_standing",
        "reputation_standing",
        "resource_type",
        "resource_type_cargo_container",
        "ship_type",
        "ship_type_loadout_digest",
        "ship_type_loadout_port",
        "ship_type_p4k_variant",
        "ship_type_paint",
        "ship_type_rsi_identity",
        "ship_type_uex_alias",
        "shop",
        "shop_item",
        "space_station",
        "star_system",
        "starmap_object",
        "terminal",
        "uex_category");
  }
}
