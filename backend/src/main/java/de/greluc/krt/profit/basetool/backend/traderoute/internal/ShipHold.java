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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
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
 * @param certainty how much is known of it
 */
public record ShipHold(
    int scu, @NotNull @Unmodifiable List<Integer> containerSizes, Certainty certainty) {

  /** How much is known of a hold. */
  public enum Certainty {
    /** Its size is stated. */
    KNOWN,
    /** The type's hold stands in for a loadout's unknown one. */
    ESTIMATED,
    /** Nothing states its size; it counts as 0 SCU. */
    UNKNOWN
  }

  /** Copies the sizes. */
  public ShipHold {
    containerSizes = List.copyOf(containerSizes);
  }

  /**
   * Reads the hold of a ship type as it comes from the factory. An ore hold is none.
   *
   * @param type the ship type
   * @return its hold
   */
  @NotNull
  public static ShipHold ofType(@NotNull ShipType type) {
    BigDecimal scu = type.tradeCapacityScu();
    boolean oreOnly = scu == null && type.cargoCapacityScu() != null;
    return new ShipHold(
        scu == null ? 0 : whole(scu),
        type.getContainerSizes() == null ? List.of() : type.getContainerSizes(),
        scu == null && !oreOnly ? Certainty.UNKNOWN : Certainty.KNOWN);
  }

  /**
   * Takes a hold stated by explicit values.
   *
   * @param values the values
   * @return the hold
   */
  @NotNull
  static ShipHold of(@NotNull RouteShipValues values) {
    return new ShipHold(
        values.scu(),
        values.containerSizes(),
        values.scuEstimated() ? Certainty.ESTIMATED : Certainty.KNOWN);
  }

  /**
   * Reads the hold of a ship with a loadout.
   *
   * @param type its type
   * @param cargo what the loadout says about its cargo
   * @return its hold
   */
  @NotNull
  public static ShipHold of(@NotNull ShipType type, @NotNull OutfitCargo cargo) {
    return switch (cargo) {
      case OutfitCargo.AsType() -> ofType(type);
      case OutfitCargo.Amount(double scu, List<Double> sizes) ->
          sizes == null
              ? new ShipHold(whole(BigDecimal.valueOf(scu)), List.of(), Certainty.KNOWN)
              : taking(whole(BigDecimal.valueOf(scu)), boxes(sizes));
      case OutfitCargo.Unknown() -> {
        ShipHold factory = ofType(type);
        yield new ShipHold(
            factory.scu(),
            factory.containerSizes(),
            factory.scu() == 0 ? Certainty.UNKNOWN : Certainty.ESTIMATED);
      }
    };
  }

  /**
   * Tells why there is no room for cargo.
   *
   * @param cargo what the ship's loadout says about its cargo, or {@code null} without one
   * @return the reason, or {@code null} when there is room
   */
  @Nullable
  public NoHoldReason reasonOfNoRoom(@Nullable OutfitCargo cargo) {
    if (scu > 0) {
      return null;
    }
    if (certainty == Certainty.UNKNOWN) {
      return NoHoldReason.CARGO_UNKNOWN;
    }
    return cargo instanceof OutfitCargo.Amount
        ? NoHoldReason.NO_CARGO_IN_LOADOUT
        : NoHoldReason.NO_CARGO;
  }

  /** A hold known to take no box a commodity is traded in is none. */
  @NotNull
  private static ShipHold taking(int scu, @NotNull List<Integer> boxes) {
    return new ShipHold(boxes.isEmpty() ? 0 : scu, boxes, Certainty.KNOWN);
  }

  /** Leaves out the sizes below one SCU, which no commodity is traded in. */
  @NotNull
  private static List<Integer> boxes(@NotNull List<Double> sizes) {
    return sizes.stream()
        .map(size -> whole(BigDecimal.valueOf(size)))
        .filter(size -> size > 0)
        .toList();
  }

  private static int whole(@NotNull BigDecimal scu) {
    return scu.setScale(0, RoundingMode.DOWN).intValueExact();
  }
}
