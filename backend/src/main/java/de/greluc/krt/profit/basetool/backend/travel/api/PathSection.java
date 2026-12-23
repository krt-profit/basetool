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

package de.greluc.krt.profit.basetool.backend.travel.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import org.jetbrains.annotations.NotNull;

/** The way from one point of a leg's path to the next. */
public sealed interface PathSection {

  /**
   * Returns the length of the way.
   *
   * @return the length in metres
   */
  double metres();

  /**
   * One quantum jump along a straight line.
   *
   * @param metres its length in metres
   */
  record Jump(double metres) implements PathSection {}

  /**
   * The way over the surface of the body both points stand on (REQ-TRADE-010).
   *
   * @param metres the length of the arc in metres
   */
  record Arc(double metres) implements PathSection {}

  /**
   * The way through a jump tunnel. It adds time but no distance.
   *
   * @param edge the tunnel in flying direction
   */
  record Crossing(@NotNull JumpEdge edge) implements PathSection {

    /**
     * Names the tunnel whichever way it is flown.
     *
     * @return its jump connection
     */
    @NotNull
    public JumpConnection connection() {
      return JumpConnection.of(edge);
    }

    @Override
    public double metres() {
      return 0;
    }
  }
}
