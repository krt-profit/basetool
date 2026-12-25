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

package de.greluc.krt.profit.basetool.frontend.loadout.model;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The choice of what the values are compared with (REQ-LCALC-008).
 *
 * @param options the bases on offer, without stored loadouts when these could not be read
 * @param chosen the value of the chosen option, or {@code null} without a comparison
 * @param unavailable whether the values of the chosen basis could not be read
 */
public record ComparisonPanel(
    @NotNull @Unmodifiable List<BasisOption> options,
    @Nullable String chosen,
    boolean unavailable) {

  /**
   * Copies the options.
   *
   * @param options the bases on offer
   * @param chosen the value of the chosen option
   * @param unavailable whether the values of the chosen basis could not be read
   */
  public ComparisonPanel {
    options = List.copyOf(options);
  }

  /**
   * Tells whether the basis is a stored loadout, whose own weapon assignment does not count.
   *
   * @return {@code true} for a stored loadout
   */
  public boolean storedLoadout() {
    return chosen != null && BasisChoice.of(chosen).loadoutId() != null;
  }
}
