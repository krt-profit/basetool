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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipe;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftingRecipeReader;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Resolves and computes a loadout for a reader other than its owner. It checks no access; the
 * caller decides who reads and drops what the reader may not see. Callers hold a transaction.
 */
@Component
@RequiredArgsConstructor
class ShownLoadoutReader {

  private final ShipLoadoutReader reader;
  private final CraftingRecipeReader recipeReader;
  private final LoadoutCalculator calculator;
  private final LoadoutCalculationMetrics metrics;
  private final LoadoutDisputes disputes;

  /**
   * Resolves some equipment and computes its values.
   *
   * @param type the ship type
   * @param equipment what the owner set, without anything the reader may not learn from the values
   * @return the loadout; no entry tells whether the reader owns a blueprint
   */
  @NotNull
  ShownLoadout read(@NotNull ShipType type, @NotNull LoadoutEquipment equipment) {
    ShipLoadout loadout = reader.read(type, equipment);
    ResolvedLoadout resolved = loadout.resolved();
    Map<UUID, List<CraftingRecipe>> recipes =
        recipeReader.recipesOf(equipment.parts(SlotEntry::crafted));
    LoadoutViewMapper mapper =
        new LoadoutViewMapper(loadout.catalogue(), recipes, Map.of(), equipment.assignments());
    List<ResolvedSlotDto> slots = mapper.slots(resolved);
    boolean dormant = loadout.dormant();
    return new ShownLoadout(
        dormant,
        LoadoutViewMapper.paint(resolved.paint()),
        slots,
        dormant ? 0 : resolved.withoutSlot().size(),
        dormant ? List.of() : SlotQualityDto.listOf(slots, PartRecipeDto.listOf(recipes)),
        dormant ? null : calculated(type, equipment, resolved));
  }

  private @NotNull SharedCalculationDto calculated(
      @NotNull ShipType type,
      @NotNull LoadoutEquipment equipment,
      @NotNull ResolvedLoadout resolved) {
    return metrics.time(() -> {
      String build = calculator.build();
      return new SharedCalculationDto(
          build,
          LoadoutCalculator.FORMULA_VERSION,
          disputes.of(type.getId(), build),
          values(type, equipment, resolved),
          standard(type, equipment));
    });
  }

  private @NotNull LoadoutValuesDto standard(
      @NotNull ShipType type, @NotNull LoadoutEquipment equipment) {
    LoadoutEquipment standard = equipment.withEntries(LoadoutEquipment.NONE.entries());
    return values(type, standard, reader.readCarrying(type, standard).resolved());
  }

  private @NotNull LoadoutValuesDto values(
      @NotNull ShipType type,
      @NotNull LoadoutEquipment equipment,
      @NotNull ResolvedLoadout resolved) {
    return calculator.values(type, equipment, resolved, calculator.parts(resolved));
  }
}
