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

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemFact;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutItemValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutPort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MissileValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PilotControlValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceOutputValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Builds mounted factory parts for tests of the calculator that need no database. */
final class CountedPartFixtures {

  private CountedPartFixtures() {}

  /**
   * Mounts a ship weapon with one fire mode.
   *
   * @param slot the slot
   * @param mode the fire mode
   * @param quality what the qualities make of its values
   * @return the part
   */
  static @NotNull CountedPart gun(
      @NotNull String slot, @NotNull WeaponFireMode mode, @NotNull QualityEffect quality) {
    return gun(slot, List.of(mode), quality);
  }

  /**
   * Mounts a ship weapon.
   *
   * @param slot the slot
   * @param modes the entries of its fire modes
   * @param quality what the qualities make of its values
   * @return the part
   */
  static @NotNull CountedPart gun(
      @NotNull String slot, @NotNull List<WeaponFireMode> modes, @NotNull QualityEffect quality) {
    return known(
        slot,
        "WeaponGun",
        new LoadoutItemValues(Map.of(), Map.of(), modes, null, null, null, null, null, null, null),
        quality);
  }

  /**
   * Mounts a missile.
   *
   * @param slot the slot
   * @param damage its damage, or {@code null} when it states none
   * @return the part
   */
  static @NotNull CountedPart missile(@NotNull String slot, @Nullable DamageByType damage) {
    MissileValues missile = damage == null ? null : new MissileValues(damage, null, null);
    return known(
        slot,
        "Missile",
        new LoadoutItemValues(
            Map.of(), Map.of(), List.of(), null, missile, null, null, null, null, null),
        QualityEffect.NONE);
  }

  /**
   * Mounts a shield generator.
   *
   * @param slot the slot
   * @param health its capacity, or {@code null} when it states none
   * @param quality what the qualities make of it
   * @return the part
   */
  static @NotNull CountedPart shield(
      @NotNull String slot, @Nullable Double health, @NotNull QualityEffect quality) {
    Map<BlueprintStatProperty, Double> stats =
        health == null ? Map.of() : Map.of(BlueprintStatProperty.SHIELD_MAX_HEALTH, health);
    return known(
        slot,
        "Shield",
        new LoadoutItemValues(stats, Map.of(), List.of(), null, null, null, null, null, null, null),
        quality);
  }

  /**
   * Mounts a cargo grid, the factory part of its slot.
   *
   * @param slot the slot
   * @param scu its capacity, or {@code null} when it states none
   * @param miningOnly whether it takes mined goods only, or {@code null} when it does not state it
   * @param purpose what the ship uses it for, or {@code null} when it is not stated
   * @return the part
   */
  static @NotNull CountedPart grid(
      @NotNull String slot,
      @Nullable Double scu,
      @Nullable Boolean miningOnly,
      @Nullable CargoPurpose purpose) {
    CargoGridValues grid = scu == null ? null : new CargoGridValues(scu, miningOnly, List.of());
    return mounted(
        slot,
        "CargoGrid",
        item("CargoGrid"),
        purpose,
        new LoadoutItemValues(
            Map.of(), Map.of(), List.of(), grid, null, null, null, null, null, null),
        QualityEffect.NONE);
  }

  /**
   * Mounts a power plant or a cooler.
   *
   * @param slot the slot
   * @param power whether it generates power, else coolant
   * @param amount what it generates, or {@code null} when it states nothing
   * @param unit the unit of the amount
   * @return the part
   */
  static @NotNull CountedPart generator(
      @NotNull String slot,
      boolean power,
      @Nullable Double amount,
      @NotNull ResourceFlowUnit unit) {
    ResourceOutputValues output =
        power
            ? new ResourceOutputValues(amount, unit, null, null)
            : new ResourceOutputValues(null, null, amount, unit);
    return known(
        slot,
        power ? "PowerPlant" : "Cooler",
        new LoadoutItemValues(
            Map.of(),
            Map.of(),
            List.of(),
            null,
            null,
            amount == null ? null : output,
            null,
            null,
            null,
            null),
        QualityEffect.NONE);
  }

  /**
   * Mounts a part that draws power or coolant.
   *
   * @param slot the slot
   * @param power whether it draws power, else coolant
   * @param amount what it draws, or {@code null} for a part the catalogue does not know
   * @param unit the unit of the amount
   * @return the part
   */
  static @NotNull CountedPart consumer(
      @NotNull String slot,
      boolean power,
      @Nullable Double amount,
      @NotNull ResourceFlowUnit unit) {
    if (amount == null) {
      return mounted(slot, "Radar", null, null, LoadoutItemValues.NONE, QualityEffect.NONE);
    }
    GameItemFact fact = GameItemFact.COOLANT_CONSUMPTION;
    if (power) {
      fact =
          unit == ResourceFlowUnit.POWER_SEGMENT
              ? GameItemFact.POWER_CONSUMPTION_SEGMENTS
              : GameItemFact.POWER_CONSUMPTION_SRU;
    }
    return known(
        slot,
        "Radar",
        new LoadoutItemValues(
            Map.of(), Map.of(fact, amount), List.of(), null, null, null, null, null, null, null),
        QualityEffect.NONE);
  }

  /**
   * Counts the part of a slot that states who fires it.
   *
   * @param slot the slot with its part
   * @param vehiclePilot whether the pilot can, or {@code null} when it is not stated
   * @return the part
   */
  static @NotNull CountedPart piloted(@NotNull ResolvedSlot slot, @Nullable Boolean vehiclePilot) {
    PilotControlValues control = vehiclePilot == null ? null : new PilotControlValues(vehiclePilot);
    return new CountedPart(
        slot,
        new LoadoutItemValues(
            Map.of(), Map.of(), List.of(), null, null, null, null, null, null, control),
        QualityEffect.NONE,
        false);
  }

  private static @NotNull CountedPart known(
      @NotNull String slot,
      @NotNull String type,
      @NotNull LoadoutItemValues values,
      @NotNull QualityEffect quality) {
    return mounted(slot, type, item(type), null, values, quality);
  }

  /**
   * Builds an item of size 1.
   *
   * @param type its item type, which is its name as well
   * @return the item
   */
  static @NotNull LoadoutItem item(@NotNull String type) {
    return new LoadoutItem(UUID.randomUUID(), type, null, type, null, 1, true, null);
  }

  private static @NotNull CountedPart mounted(
      @NotNull String slot,
      @NotNull String type,
      @Nullable LoadoutItem item,
      @Nullable CargoPurpose purpose,
      @NotNull LoadoutItemValues values,
      @NotNull QualityEffect quality) {
    UUID itemId = item == null ? null : item.id();
    LoadoutPort port =
        new LoadoutPort(
            slot,
            null,
            null,
            1,
            1,
            List.of(type),
            List.of(),
            List.of(),
            false,
            false,
            true,
            false,
            UUID.randomUUID(),
            false,
            itemId,
            purpose,
            List.of());
    return new CountedPart(
        new ResolvedSlot(
            slot,
            port,
            LoadoutSlotKind.ofType(type),
            true,
            PartOrigin.DEFAULT,
            itemId,
            item,
            null,
            null,
            List.of(),
            true),
        values,
        quality,
        false);
  }
}
