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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Evidence for loading advice on one ship (REQ-TRADE-018).
 *
 * @param hold how reliable the hold and its sizes are
 * @param loadingDock whether UEX reports a dock, null when unknown
 * @param gridSizes reported sizes in SCU across the grids, null when unknown
 * @param grids the individual freight grids when complete
 */
public record RoutePacking(
    @NotNull Hold hold,
    @Nullable Boolean loadingDock,
    @Nullable @Unmodifiable List<Integer> gridSizes,
    @NotNull @Unmodifiable List<Grid> grids) {

  /** Copies the evidence. */
  public RoutePacking {
    gridSizes = gridSizes == null ? null : List.copyOf(gridSizes);
    grids = List.copyOf(grids);
  }

  /** Which cargo information can be checked against the ship's current grids. */
  public enum Hold {
    /** The ship was resolved with its type or loadout. */
    CURRENT,
    /** The dimensions are known but the individual grids did not travel with them. */
    FROZEN,
    /** Even the capacity is a fallback. */
    ESTIMATED
  }

  /**
   * One freight grid with known container sizes.
   *
   * @param capacityScu the whole SCU the grid holds
   * @param sizes the whole box sizes the grid takes in SCU
   */
  public record Grid(int capacityScu, @NotNull @Unmodifiable List<Integer> sizes) {
    /** Copies the sizes. */
    public Grid {
      sizes = List.copyOf(sizes);
    }
  }
}
