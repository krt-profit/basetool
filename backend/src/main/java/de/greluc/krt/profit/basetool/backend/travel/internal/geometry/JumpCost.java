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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import de.greluc.krt.profit.basetool.backend.travel.internal.time.JumpPace;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/** What a way of jumps costs: the time of each ship, the distance and the number of jumps. */
final class JumpCost {

  /** Orders by the time of the slowest ship, then by distance, then by jumps (REQ-TRADE-012). */
  static final Comparator<JumpCost> CHEAPEST_FIRST =
      Comparator.comparingDouble(JumpCost::slowestSeconds)
          .thenComparingDouble(cost -> cost.metres)
          .thenComparingInt(cost -> cost.jumps);

  /** The time of each ship in seconds, empty without one. */
  private final double[] seconds;

  private final double metres;
  private final int jumps;

  private JumpCost(double[] seconds, double metres, int jumps) {
    this.seconds = seconds;
    this.metres = metres;
    this.jumps = jumps;
  }

  /**
   * Starts a way. The first jump's overhead differs from that of the others by a constant, which is
   * charged here, so every jump costs the same afterwards.
   *
   * @param paces the pace of each ship
   * @return the cost before the first jump
   */
  @NotNull
  static JumpCost ofStart(@NotNull List<JumpPace> paces) {
    return new JumpCost(paces.stream().mapToDouble(JumpPace::firstJumpSurcharge).toArray(), 0, 0);
  }

  /**
   * Adds a jump.
   *
   * @param length its length in metres
   * @param paces the pace of each ship, in the order of the start
   * @return the cost of the longer way
   */
  @NotNull
  JumpCost afterJump(double length, @NotNull List<JumpPace> paces) {
    double[] after = new double[seconds.length];
    for (int ship = 0; ship < after.length; ship++) {
      after[ship] = seconds[ship] + paces.get(ship).furtherJumpSeconds(length);
    }
    return new JumpCost(after, metres + length, jumps + 1);
  }

  /**
   * Whether no way that continues the other one beats this one continued alike.
   *
   * @param other the cost of another way to the same place
   * @return {@code true} when the other way need not be followed
   */
  boolean isNowhereWorseThan(@NotNull JumpCost other) {
    boolean isFasterForAll = seconds.length > 0;
    for (int ship = 0; ship < seconds.length; ship++) {
      if (seconds[ship] > other.seconds[ship]) {
        return false;
      }
      isFasterForAll &= seconds[ship] < other.seconds[ship];
    }
    return isFasterForAll
        || metres < other.metres
        || (metres == other.metres && jumps <= other.jumps);
  }

  private double slowestSeconds() {
    double slowest = seconds.length == 0 ? 0 : Double.NEGATIVE_INFINITY;
    for (double ship : seconds) {
      slowest = Math.max(slowest, ship);
    }
    return slowest;
  }
}
