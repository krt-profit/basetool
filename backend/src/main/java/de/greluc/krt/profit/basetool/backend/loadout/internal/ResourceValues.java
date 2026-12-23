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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Adds up the power, cooling and cargo of a loadout (REQ-LCALC-003, REQ-LCALC-004). */
final class ResourceValues {

  /** The item type of a cargo grid, which no slot takes. */
  private static final String CARGO_GRID = "CargoGrid";

  /** The facts that state the power a component draws while online, by unit. */
  private static final Map<ResourceFlowUnit, GameItemFact> POWER_DRAWN =
      Map.of(
          ResourceFlowUnit.POWER_SEGMENT, GameItemFact.POWER_CONSUMPTION_SEGMENTS,
          ResourceFlowUnit.SRU_PER_SECOND, GameItemFact.POWER_CONSUMPTION_SRU);

  /** The fact that states the coolant a component draws while online, by unit. */
  private static final Map<ResourceFlowUnit, GameItemFact> COOLANT_DRAWN =
      Map.of(ResourceFlowUnit.SRU_PER_SECOND, GameItemFact.COOLANT_CONSUMPTION);

  private ResourceValues() {}

  /**
   * Adds up the resources of a loadout.
   *
   * @param parts the mounted parts
   * @param powerPools the ship type's power pools, or {@code null}
   * @return the sums
   */
  static @NotNull LoadoutResourcesDto of(
      @NotNull List<CountedPart> parts, @Nullable ShipPowerPools powerPools) {
    return new LoadoutResourcesDto(
        new LoadoutFlowsDto(
            generated(parts, LoadoutSlotKind.POWER_PLANT, ResourceValues::powerOutput),
            drawn(parts, POWER_DRAWN)),
        new LoadoutFlowsDto(
            generated(parts, LoadoutSlotKind.COOLER, ResourceValues::coolantOutput),
            drawn(parts, COOLANT_DRAWN)),
        powerPools,
        cargo(parts));
  }

  /**
   * Adds up what the parts generate of a resource.
   *
   * @param parts the mounted parts
   * @param generator the equipment that has to state what it generates
   * @param output returns what a part generates, empty when it states nothing
   * @return the amounts by unit, or {@code null} without a generator
   */
  private static @Nullable LoadoutSumDto<Map<ResourceFlowUnit, Double>> generated(
      @NotNull List<CountedPart> parts,
      @NotNull LoadoutSlotKind generator,
      @NotNull Function<CountedPart, Map<ResourceFlowUnit, Double>> output) {
    InstalledSum<Map<ResourceFlowUnit, Double>> sum = new InstalledSum<>(ResourceValues::plus);
    for (CountedPart part : parts) {
      Map<ResourceFlowUnit, Double> amounts = output.apply(part);
      if (!amounts.isEmpty()) {
        sum.add(part.named(), amounts, List.of());
      } else if (part.kind() == generator) {
        sum.add(part.named(), null, List.of());
      }
    }
    return sum.total();
  }

  /**
   * Adds up what the parts draw of a resource while online. A known part that states no draw has
   * none; whether a part the catalogue does not know draws is unknown.
   *
   * @param parts the mounted parts
   * @param facts the facts that state the draw, by unit
   * @return the amounts by unit, or {@code null} when nothing draws the resource
   */
  private static @Nullable LoadoutSumDto<Map<ResourceFlowUnit, Double>> drawn(
      @NotNull List<CountedPart> parts, @NotNull Map<ResourceFlowUnit, GameItemFact> facts) {
    InstalledSum<Map<ResourceFlowUnit, Double>> sum = new InstalledSum<>(ResourceValues::plus);
    for (CountedPart part : parts) {
      Map<ResourceFlowUnit, Double> amounts = new EnumMap<>(ResourceFlowUnit.class);
      facts.forEach((unit, fact) -> {
        Double amount = part.values().facts().get(fact);
        if (amount != null) {
          amounts.put(unit, amount);
        }
      });
      if (!amounts.isEmpty()) {
        sum.add(part.named(), amounts, List.of());
      } else if (part.slot().unknownPart()) {
        sum.add(part.named(), null, List.of());
      }
    }
    return sum.total();
  }

  /**
   * Adds up the capacity of the cargo grids. A grid for mined goods only does not count.
   *
   * @param parts the mounted parts
   * @return the capacity in SCU, or {@code null} without a grid that counts
   */
  static @Nullable LoadoutSumDto<Double> cargo(@NotNull List<CountedPart> parts) {
    InstalledSum<Double> sum = new InstalledSum<>(Double::sum);
    for (CountedPart part : parts) {
      if (!part.isOfType(CARGO_GRID)) {
        continue;
      }
      CargoGridValues grid = part.values().cargoGrid();
      Boolean miningOnly = grid == null ? null : grid.miningOnly();
      if (!Boolean.TRUE.equals(miningOnly)) {
        sum.add(
            part.named(),
            grid == null || miningOnly == null ? null : grid.capacityScu(),
            List.of());
      }
    }
    return sum.total();
  }

  private static @NotNull Map<ResourceFlowUnit, Double> powerOutput(@NotNull CountedPart part) {
    ResourceOutputValues output = part.values().output();
    return output == null
        ? Map.of()
        : amount(part, BlueprintStatProperty.POWER_GENERATION, output.power(), output.powerUnit());
  }

  private static @NotNull Map<ResourceFlowUnit, Double> coolantOutput(@NotNull CountedPart part) {
    ResourceOutputValues output = part.values().output();
    return output == null
        ? Map.of()
        : amount(
            part, BlueprintStatProperty.COOLANT_GENERATION, output.coolant(), output.coolantUnit());
  }

  /**
   * Returns a generated amount at the qualities of the entry.
   *
   * @param part the part
   * @param property the property a recipe names the amount by
   * @param stored the stored amount, or {@code null}
   * @param unit its unit, or {@code null}
   * @return the amount by its unit, empty when it is unknown
   */
  private static @NotNull Map<ResourceFlowUnit, Double> amount(
      @NotNull CountedPart part,
      @NotNull BlueprintStatProperty property,
      @Nullable Double stored,
      @Nullable ResourceFlowUnit unit) {
    Double amount = part.quality().valueOf(property, stored).value();
    return amount == null || unit == null ? Map.of() : Map.of(unit, amount);
  }

  private static @NotNull Map<ResourceFlowUnit, Double> plus(
      @NotNull Map<ResourceFlowUnit, Double> before, @NotNull Map<ResourceFlowUnit, Double> more) {
    Map<ResourceFlowUnit, Double> sums = new EnumMap<>(before);
    more.forEach((unit, amount) -> sums.merge(unit, amount, Double::sum));
    return Collections.unmodifiableMap(sums);
  }
}
