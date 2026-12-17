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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Picks the freight containers out of the space the cargo items take (REQ-P4K-104, ADR-0459).
 *
 * <p>A container size is a whole number of SCU: hand-carried boxes, eighth-SCU boxes and the
 * placeholder volume of a prop state other volumes. A few items state a container's volume with
 * another shape's dimensions, so each size takes the shape most items of that volume state; on a
 * tie, the box whose extents, compared from the smallest, are shorter.
 */
final class P4kCargoContainers {

  /** Orders boxes by their extents, smallest extent first. */
  private static final Comparator<P4kCargoBox> SHORTER_FIRST =
      Comparator.comparingDouble(P4kCargoBox::small)
          .thenComparingDouble(P4kCargoBox::middle)
          .thenComparingDouble(P4kCargoBox::large);

  /** Orders the shapes of one volume: the one most items state first, then the shorter box. */
  private static final Comparator<Map.Entry<P4kCargoShape, Tally>> PREFERRED =
      Comparator.<Map.Entry<P4kCargoShape, Tally>>comparingInt(entry -> -entry.getValue().items())
          .thenComparing(entry -> entry.getKey().box(), SHORTER_FIRST);

  /** Non-instantiable holder of a static helper. */
  private P4kCargoContainers() {}

  /**
   * How many item definitions state one shape, and the most open of their origins.
   *
   * @param items the number of definitions stating the shape
   * @param origin {@link P4kValueOrigin#UNENCRYPTED} when one of them states it in readable cells,
   *     else {@link P4kValueOrigin#ENCRYPTED}
   */
  private record Tally(int items, @NotNull P4kValueOrigin origin) {

    /**
     * Joins the statements of the same shape.
     *
     * @param other the statements read next
     * @return the joint count with the more open origin
     */
    @NotNull
    Tally plus(@NotNull Tally other) {
      P4kValueOrigin open = origin == P4kValueOrigin.UNENCRYPTED ? origin : other.origin();
      return new Tally(items + other.items(), open);
    }
  }

  /**
   * Picks one shape per container size from the occupancy the item definitions state.
   *
   * @param occupancies the space each definition takes, the absent value for one that states none
   * @return the containers' shapes, one per size, each with {@link P4kValueOrigin#UNENCRYPTED} when
   *     one definition states that shape in readable cells, else {@link P4kValueOrigin#ENCRYPTED};
   *     empty when no definition states a whole number of SCU
   */
  @NotNull
  @Unmodifiable
  static Map<P4kCargoShape, P4kValueOrigin> of(
      @NotNull Iterable<P4kSourced<P4kCargoShape>> occupancies) {
    Map<P4kCargoShape, Tally> tallies = new HashMap<>();
    for (P4kSourced<P4kCargoShape> occupancy : occupancies) {
      P4kCargoShape shape = occupancy.value();
      if (shape != null && isWholeScu(shape.scu())) {
        tallies.merge(shape, new Tally(1, occupancy.origin()), Tally::plus);
      }
    }
    return tallies.entrySet().stream()
        .collect(
            Collectors.toMap(
                entry -> entry.getKey().scu(),
                Function.identity(),
                BinaryOperator.minBy(PREFERRED)))
        .values()
        .stream()
        .collect(
            Collectors.toUnmodifiableMap(Map.Entry::getKey, entry -> entry.getValue().origin()));
  }

  /**
   * Whether a volume is a whole number of SCU.
   *
   * @param scu the volume in SCU
   * @return {@code true} when it has no fractional part
   */
  private static boolean isWholeScu(double scu) {
    return Double.compare(scu, Math.rint(scu)) == 0;
  }
}
