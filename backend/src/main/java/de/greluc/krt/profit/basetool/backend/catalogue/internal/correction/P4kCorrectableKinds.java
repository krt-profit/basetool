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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintCategoryDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintPoolDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCargoLoadingRuleDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCommodityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kContractScenarioDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kFactionReputationDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGameFactionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationContextDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationPerkListDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationScopeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kReputationStandingDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import org.jetbrains.annotations.NotNull;

/**
 * The kinds a correction can address and the parsed record class of each (REQ-P4K-091): every kind
 * with a record of its own, so not the pledge dataset.
 */
final class P4kCorrectableKinds {

  /** Non-instantiable. */
  private P4kCorrectableKinds() {}

  /**
   * Tells whether a correction can address a kind.
   *
   * @param kind the kind
   * @return {@code true} for every kind but {@link P4kKind#SHIP_PLEDGE}
   */
  static boolean isCorrectable(@NotNull P4kKind kind) {
    return kind != P4kKind.SHIP_PLEDGE;
  }

  /**
   * Returns the record class the import parses a kind into.
   *
   * @param kind a correctable kind
   * @return the record class
   * @throws IllegalArgumentException when the kind is not correctable
   */
  @NotNull
  static Class<? extends Record> recordClass(@NotNull P4kKind kind) {
    return switch (kind) {
      case MANUFACTURER -> P4kManufacturerDto.class;
      case ITEM -> P4kItemDto.class;
      case SHIP -> P4kShipDto.class;
      case COMMODITY -> P4kCommodityDto.class;
      case BLUEPRINT -> P4kBlueprintDto.class;
      case STARMAP_OBJECT -> P4kStarmapObjectDto.class;
      case SHOP -> P4kShopDto.class;
      case RESOURCE_GROUP -> P4kResourceGroupDto.class;
      case BLUEPRINT_CATEGORY -> P4kBlueprintCategoryDto.class;
      case REPUTATION_STANDING -> P4kReputationStandingDto.class;
      case REPUTATION_SCOPE -> P4kReputationScopeDto.class;
      case REPUTATION_CONTEXT -> P4kReputationContextDto.class;
      case REPUTATION_PERK_LIST -> P4kReputationPerkListDto.class;
      case FACTION_REPUTATION -> P4kFactionReputationDto.class;
      case GAME_FACTION -> P4kGameFactionDto.class;
      case BLUEPRINT_POOL -> P4kBlueprintPoolDto.class;
      case CONTRACT -> P4kContractDto.class;
      case CONTRACT_SCENARIO -> P4kContractScenarioDto.class;
      case RESOURCE_TYPE -> P4kResourceTypeDto.class;
      case CARGO_LOADING_RULE -> P4kCargoLoadingRuleDto.class;
      case SHIP_PLEDGE ->
          throw new IllegalArgumentException("The pledge dataset is not correctable.");
    };
  }
}
