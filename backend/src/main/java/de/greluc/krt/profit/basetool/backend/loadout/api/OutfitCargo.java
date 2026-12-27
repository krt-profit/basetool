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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** What a loadout says about the cargo a ship carries (REQ-LOADOUT-044). */
public sealed interface OutfitCargo {

  /** The loadout changes no part that carries a cargo grid, so what is known of the type holds. */
  record AsType() implements OutfitCargo {}

  /**
   * The normal cargo hold of the loadout, without workbenches and mined goods.
   *
   * @param scu their capacity in SCU, 0 without a grid
   * @param containerScu the container sizes in SCU any of them takes, ascending; empty when none
   *     takes one, {@code null} when they are not known
   */
  record Amount(double scu, @Nullable @Unmodifiable List<Double> containerScu)
      implements OutfitCargo {

    /**
     * Copies the sizes.
     *
     * @param scu the capacity
     * @param containerScu the container sizes
     */
    public Amount {
      containerScu = containerScu == null ? null : List.copyOf(containerScu);
    }
  }

  /** The loadout mounts a cargo grid whose capacity or use is not known. */
  record Unknown() implements OutfitCargo {}
}
