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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.loadout.api.OutfitCargo;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The hold a ship carries trade goods in (REQ-TRADE-018).
 *
 * @param scu its whole SCU
 * @param containerSizes the box sizes it takes, empty when nothing states them
 * @param estimated whether the type's hold stands in for a loadout's unknown one
 */
record ShipHold(int scu, @NotNull @Unmodifiable List<Integer> containerSizes, boolean estimated) {

  /** Copies the sizes. */
  ShipHold {
    containerSizes = List.copyOf(containerSizes);
  }

  /**
   * Reads the hold of a ship type as it comes from the factory.
   *
   * @param type the ship type
   * @return its hold
   */
  @NotNull
  static ShipHold ofType(@NotNull ShipType type) {
    BigDecimal scu = type.tradeCapacityScu();
    return new ShipHold(
        scu == null ? 0 : whole(scu),
        type.getContainerSizes() == null ? List.of() : type.getContainerSizes(),
        false);
  }

  /**
   * Reads the hold of a ship with a loadout.
   *
   * @param type its type
   * @param cargo what the loadout says about its cargo
   * @return its hold
   */
  @NotNull
  static ShipHold of(@NotNull ShipType type, @NotNull OutfitCargo cargo) {
    return switch (cargo) {
      case OutfitCargo.AsType() -> ofType(type);
      case OutfitCargo.Amount(double scu, List<Double> sizes) ->
          new ShipHold(whole(BigDecimal.valueOf(scu)), boxes(sizes), false);
      case OutfitCargo.Unknown() -> {
        ShipHold factory = ofType(type);
        yield new ShipHold(factory.scu(), factory.containerSizes(), true);
      }
    };
  }

  /** Leaves out the sizes below one SCU, which no commodity is traded in. */
  @NotNull
  private static List<Integer> boxes(@Nullable List<Double> sizes) {
    return sizes == null
        ? List.of()
        : sizes.stream()
            .map(size -> whole(BigDecimal.valueOf(size)))
            .filter(size -> size > 0)
            .toList();
  }

  private static int whole(@NotNull BigDecimal scu) {
    return scu.setScale(0, RoundingMode.DOWN).intValueExact();
  }
}
