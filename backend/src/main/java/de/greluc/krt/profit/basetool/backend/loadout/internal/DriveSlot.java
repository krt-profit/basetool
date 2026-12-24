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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedValue;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.travel.api.StoredShipDrive;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The slot of a resolved loadout that holds the ship's quantum drive (REQ-LOADOUT-044). */
final class DriveSlot {

  /**
   * Orders the drive slots of a ship as {@code QuantumDriveCatalogue} orders its ports: with a
   * factory drive first, then the ship's own, then by name.
   */
  private static final Comparator<ResolvedSlot> MOST_LIKELY_FIRST =
      Comparator.<ResolvedSlot, Boolean>comparing(slot -> slot.port().itemId() == null)
          .thenComparing(slot -> !slot.port().vehiclePort())
          .thenComparing(slot -> slot.port().name());

  private DriveSlot() {}

  /**
   * Tells whether a slot takes a quantum drive.
   *
   * @param slot the slot
   * @return {@code true} for a drive's slot
   */
  static boolean isDrive(@NotNull ResolvedSlot slot) {
    return slot.kind() == LoadoutSlotKind.QUANTUM_DRIVE;
  }

  /**
   * Finds the slot.
   *
   * @param loadout the resolved loadout
   * @return the slot, or {@code null} for a ship that takes no quantum drive
   */
  static @Nullable ResolvedSlot of(@NotNull ResolvedLoadout loadout) {
    List<ResolvedSlot> slots = new ArrayList<>();
    loadout.walk(slot -> {
      if (isDrive(slot)) {
        slots.add(slot);
      }
    });
    return slots.stream().min(MOST_LIKELY_FIRST).orElse(null);
  }

  /**
   * Tells what a loadout says about the quantum drive.
   *
   * @param outfit the ship with its loadout
   * @return the drive, or {@code null} when the factory drive counts
   */
  static @Nullable StoredShipDrive driveOf(@NotNull ResolvedOutfit outfit) {
    ResolvedSlot slot = of(outfit.flown());
    if (slot == null) {
      return null;
    }
    return switch (slot.origin()) {
      case DEFAULT -> null;
      case STAND_IN -> new StoredShipDrive.Stale();
      case ENTRY ->
          slot.itemId() == null
              ? new StoredShipDrive.EmptySlot()
              : new StoredShipDrive.Fitted(slot.itemId(), craftedSpeed(slot, outfit.parts()));
    };
  }

  /**
   * Returns the speed crafting gives the drive.
   *
   * @param slot the drive's slot
   * @param parts the mounted parts
   * @return the speed in m/s, or {@code null} when the drive was not crafted or it is unknown
   */
  private static @Nullable Double craftedSpeed(
      @NotNull ResolvedSlot slot, @NotNull List<CountedPart> parts) {
    if (slot.entry() == null || !slot.entry().entry().crafted()) {
      return null;
    }
    return parts.stream()
        .filter(part -> part.slot().path().equals(slot.path()))
        .findFirst()
        .map(part -> part.stat(BlueprintStatProperty.QUANTUM_SPEED))
        .map(CraftedValue::value)
        .orElse(null);
  }
}
