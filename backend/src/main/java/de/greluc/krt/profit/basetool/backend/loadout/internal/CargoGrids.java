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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoGridValues;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.loadout.api.FreightGrid;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** The cargo grids a loadout mounts (REQ-LCALC-003, REQ-LOADOUT-044). */
final class CargoGrids {

  /** The item type of a cargo grid, which no slot takes. */
  private static final String CARGO_GRID = "CargoGrid";

  /** The port type some ships state for their grid instead of {@link #CARGO_GRID}. */
  private static final String CARGO = "Cargo";

  /** The item type of a module, which may carry a grid of its own. */
  private static final String MODULE = "Module";

  private CargoGrids() {}

  /**
   * Adds up the capacity of the normal cargo hold. The storage of a workbench and of mined goods
   * does not count; a grid of unstated use is missing in the sum.
   *
   * @param parts the mounted parts
   * @return the capacity in SCU, or {@code null} without a grid that counts
   */
  static @Nullable LoadoutSumDto<Double> capacity(@NotNull List<CountedPart> parts) {
    InstalledSum<Double> sum = new InstalledSum<>(Double::sum);
    for (CountedPart part : counting(parts)) {
      CargoGridValues grid = part.values().cargoGrid();
      sum.add(
          part.named(),
          grid == null || part.slot().cargoPurpose() == null ? null : grid.capacityScu(),
          List.of());
    }
    return sum.total();
  }

  /**
   * Tells what a loadout means for the cargo of its ship.
   *
   * @param outfit the ship with its loadout
   * @return the cargo of the type when both mount the same grids, else what the mounted grids hold
   */
  static @NotNull OutfitCargo cargoOf(@NotNull ResolvedOutfit outfit) {
    if (mountedOn(outfit.flown()).equals(mountedOn(outfit.factory()))) {
      return new OutfitCargo.AsType();
    }
    LoadoutSumDto<Double> capacity = capacity(outfit.parts());
    if (capacity == null) {
      return new OutfitCargo.Amount(0, List.of());
    }
    return capacity.state() == SumState.COMPLETE && capacity.value() != null
        ? new OutfitCargo.Amount(capacity.value(), containers(counting(outfit.parts())))
        : new OutfitCargo.Unknown();
  }

  /** Returns the individual freight grids only when each grid states its purpose and sizes. */
  static @NotNull @Unmodifiable List<FreightGrid> freightOf(@NotNull List<CountedPart> parts) {
    List<FreightGrid> grids = new ArrayList<>();
    for (CountedPart part : counting(parts)) {
      CargoGridValues grid = part.values().cargoGrid();
      if (part.slot().cargoPurpose() != CargoPurpose.FREIGHT
          || grid == null
          || grid.containerScu() == null
          || Boolean.TRUE.equals(grid.miningOnly())) {
        return List.of();
      }
      grids.add(new FreightGrid(grid.capacityScu(), grid.containerScu()));
    }
    return List.copyOf(grids);
  }

  /**
   * Joins the container sizes the grids take.
   *
   * @param grids the grids that count
   * @return the sizes in SCU, ascending and distinct, or {@code null} when a grid's are not known
   */
  private static @Nullable @Unmodifiable List<Double> containers(@NotNull List<CountedPart> grids) {
    List<Double> sizes = new ArrayList<>();
    for (CountedPart part : grids) {
      CargoGridValues grid = part.values().cargoGrid();
      if (grid == null || grid.containerScu() == null) {
        return null;
      }
      sizes.addAll(grid.containerScu());
    }
    return sizes.stream().distinct().sorted().toList();
  }

  private static @NotNull @Unmodifiable List<CountedPart> counting(
      @NotNull List<CountedPart> parts) {
    return parts.stream()
        .filter(part -> mayHoldGrid(part.slot()))
        .filter(CargoGrids::mayCarryFreight)
        .toList();
  }

  /**
   * Tells whether a grid belongs to the normal cargo hold or may belong to it.
   *
   * @param part the grid
   * @return {@code false} for the storage of a workbench or of mined goods; a grid of unstated use
   *     counts as the latter when it takes nothing but mined goods
   */
  private static boolean mayCarryFreight(@NotNull CountedPart part) {
    CargoPurpose purpose = part.slot().cargoPurpose();
    return switch (purpose) {
      case null -> {
        CargoGridValues grid = part.values().cargoGrid();
        yield grid == null || !Boolean.TRUE.equals(grid.miningOnly());
      }
      case FREIGHT -> true;
      case CRAFTING, MINING -> false;
    };
  }

  /**
   * Lists the grids of a loadout in game order.
   *
   * @param loadout the resolved loadout
   * @return the grids with their slots
   */
  private static @NotNull List<MountedGrid> mountedOn(@NotNull ResolvedLoadout loadout) {
    List<MountedGrid> grids = new ArrayList<>();
    loadout.walk(slot -> {
      if (mayHoldGrid(slot)) {
        grids.add(
            new MountedGrid(
                slot.path(), slot.itemId(), slot.unknownPart() ? slot.port().itemGuid() : null));
      }
    });
    return grids;
  }

  /**
   * Tells whether a port holds a cargo grid or may hold one the catalogue does not state.
   *
   * @param slot the port with its part
   * @return whether its part is a grid or a module whose ports are not stated; for a part of
   *     unknown type, whether the port takes a grid
   */
  static boolean mayHoldGrid(@NotNull ResolvedSlot slot) {
    return slot.holds(CARGO_GRID)
        || (slot.unknownPart() && slot.partType() == null && slot.takes(CARGO))
        || (!slot.slotsStated() && slot.holds(MODULE));
  }

  /**
   * A cargo grid on its slot.
   *
   * @param slot the slot's path
   * @param itemId the grid, or {@code null} when the catalogue does not know it
   * @param itemGuid the GUID of a grid the catalogue does not know, or {@code null}
   */
  private record MountedGrid(@NotNull String slot, @Nullable UUID itemId, @Nullable UUID itemGuid) {

    /**
     * Spells the slot the way slots are compared.
     *
     * @param slot the slot's path
     * @param itemId the grid
     * @param itemGuid the GUID of an unknown grid
     */
    private MountedGrid {
      slot = SlotEntry.key(Objects.requireNonNull(slot));
    }
  }
}
