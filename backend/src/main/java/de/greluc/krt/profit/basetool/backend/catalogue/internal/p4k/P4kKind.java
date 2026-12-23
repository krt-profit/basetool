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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** A catalogue kind the P4K import reads, with the name of its array in the catalogue. */
@RequiredArgsConstructor
public enum P4kKind {

  /** {@code manufacturers}, matched against {@code manufacturer}. */
  MANUFACTURER("manufacturers"),

  /** {@code items}, matched against {@code game_item}. */
  ITEM("items"),

  /** {@code ships}, matched against {@code ship_type}. */
  SHIP("ships"),

  /** {@code commodities}, matched against {@code material}. */
  COMMODITY("commodities"),

  /** {@code blueprints}, matched against {@code blueprint}. */
  BLUEPRINT("blueprints"),

  /** {@code starmapObjects}, imported into {@code starmap_object} (REQ-P4K-034). */
  STARMAP_OBJECT("starmapObjects"),

  /** {@code shops}, imported into {@code shop} by their unique {@code key} (REQ-P4K-042). */
  SHOP("shops"),

  /**
   * {@code resourceGroups}, the commodity categories, matched against {@code material_category}.
   */
  RESOURCE_GROUP("resourceGroups"),

  /**
   * {@code blueprintCategories}, the blueprint categories, imported into {@code
   * blueprint_category}.
   */
  BLUEPRINT_CATEGORY("blueprintCategories"),

  /**
   * {@code shipStorePledges}, p4kx's curated ships players cannot fly yet, matched against {@code
   * ship_type} by RSI identity (REQ-P4K-087); its rows carry no GUID, and no sweep stamps a row of
   * it.
   */
  SHIP_PLEDGE("shipStorePledges"),

  /**
   * {@code reputationStandings}, the ranks of the reputation ladders, imported into {@code
   * reputation_standing} (REQ-P4K-089).
   */
  REPUTATION_STANDING("reputationStandings"),

  /**
   * {@code reputationScopes}, the reputation tracks with their ladders, imported into {@code
   * reputation_scope} (REQ-P4K-089).
   */
  REPUTATION_SCOPE("reputationScopes"),

  /**
   * {@code reputationContexts}, the scopes a faction is shown with, imported into {@code
   * reputation_context} (REQ-P4K-089).
   */
  REPUTATION_CONTEXT("reputationContexts"),

  /**
   * {@code factionReputations}, the factions of the reputation system, imported into {@code
   * faction_reputation} (REQ-P4K-089).
   */
  FACTION_REPUTATION("factionReputations"),

  /**
   * {@code reputationPerks}, the rewards a faction grants at a standing, imported into {@code
   * reputation_perk_list} (REQ-P4K-090).
   */
  REPUTATION_PERK_LIST("reputationPerks"),

  /**
   * {@code factions}, how the game's factions behave towards a player, imported into {@code
   * game_faction} (REQ-P4K-090).
   */
  GAME_FACTION("factions"),

  /**
   * {@code blueprintPools}, the blueprints a contract reward draws from, imported into {@code
   * blueprint_pool} (REQ-P4K-106).
   */
  BLUEPRINT_POOL("blueprintPools"),

  /**
   * {@code contracts}, the contracts and sub contracts of the contract generators, imported into
   * {@code game_contract} (REQ-P4K-109).
   */
  CONTRACT("contracts"),

  /**
   * {@code contractScenarios}, the faction reward tiers of a contract scenario, imported into
   * {@code game_contract_scenario} (REQ-P4K-109).
   */
  CONTRACT_SCENARIO("contractScenarios"),

  /**
   * {@code resourceTypes}, the resource types with their default cargo containers, imported into
   * {@code resource_type} (REQ-P4K-113).
   */
  RESOURCE_TYPE("resourceTypes"),

  /**
   * {@code cargoLoadingRules}, the global records of the cargo loading times and fees, imported
   * into {@code cargo_loading_rule} (REQ-P4K-120).
   */
  CARGO_LOADING_RULE("cargoLoadingRules");

  /** The top-level field of the catalogue that holds this kind, also its completeness key. */
  @Getter @NotNull private final String catalogueField;

  /**
   * Whether the orphan sweep stamps rows of this kind by GUID (REQ-P4K-011); the pledge dataset's
   * entries leave through their own rule (REQ-P4K-087).
   *
   * @return {@code false} for {@link #SHIP_PLEDGE}, else {@code true}
   */
  public boolean isSwept() {
    return this != SHIP_PLEDGE;
  }
}
