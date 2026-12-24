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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutFactoryPart;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import de.greluc.krt.profit.basetool.backend.catalogue.api.UnstatedDrawValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Adds up the power, cooling and cargo of a loadout (REQ-LCALC-003, REQ-LCALC-004). */
final class ResourceValues {

  /**
   * A resource components draw.
   *
   * @param facts the facts that state the draw while online, by unit
   * @param unstated tells whether a part draws the resource without a stated amount
   */
  private record Drawn(
      @NotNull Map<ResourceFlowUnit, GameItemFact> facts,
      @NotNull Predicate<UnstatedDrawValues> unstated) {}

  private static final Drawn POWER =
      new Drawn(
          Map.of(
              ResourceFlowUnit.POWER_SEGMENT, GameItemFact.POWER_CONSUMPTION_SEGMENTS,
              ResourceFlowUnit.SRU_PER_SECOND, GameItemFact.POWER_CONSUMPTION_SRU),
          UnstatedDrawValues::power);

  private static final Drawn COOLANT =
      new Drawn(
          Map.of(ResourceFlowUnit.SRU_PER_SECOND, GameItemFact.COOLANT_CONSUMPTION),
          UnstatedDrawValues::coolant);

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
            drawn(parts, POWER)),
        new LoadoutFlowsDto(
            generated(parts, LoadoutSlotKind.COOLER, ResourceValues::coolantOutput),
            drawn(parts, COOLANT)),
        powerPools,
        CargoGrids.capacity(parts));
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
   * Adds up what the parts draw of a resource while online. A part that states no draw has none;
   * one the export mounts without defining it has none by assumption. A part known to draw an
   * unstated amount, and one nothing is stored about, is missing.
   *
   * @param parts the mounted parts
   * @param resource the resource
   * @return the amounts by unit, or {@code null} when nothing draws the resource and nothing is
   *     assumed about that
   */
  private static @Nullable LoadoutSumDto<Map<ResourceFlowUnit, Double>> drawn(
      @NotNull List<CountedPart> parts, @NotNull Drawn resource) {
    InstalledSum<Map<ResourceFlowUnit, Double>> sum = new InstalledSum<>(ResourceValues::plus);
    for (CountedPart part : parts) {
      Map<ResourceFlowUnit, Double> amounts = new EnumMap<>(ResourceFlowUnit.class);
      resource
          .facts()
          .forEach((unit, fact) -> {
            Double amount = part.values().facts().get(fact);
            if (amount != null) {
              amounts.put(unit, amount);
            }
          });
      LoadoutFactoryPart factoryPart = part.slot().factoryPart();
      if (!amounts.isEmpty()) {
        sum.add(part.named(), amounts, List.of());
      } else if (drawsUnstated(part, resource)) {
        sum.add(part.named(), null, List.of());
      } else if (factoryPart != null && !factoryPart.defined()) {
        sum.assume(ValueAssumption.UNDEFINED_PART_DRAWS_NOTHING);
      }
    }
    return sum.total();
  }

  private static boolean drawsUnstated(@NotNull CountedPart part, @NotNull Drawn resource) {
    UnstatedDrawValues unstated = part.values().unstatedDraw();
    return (unstated != null && resource.unstated().test(unstated))
        || (part.slot().unknownPart() && part.slot().factoryPart() == null);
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
