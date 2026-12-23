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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reduces fire modes to their base values, for tests that compare those alone. */
public final class P4kFireModes {

  /** Non-instantiable holder of static helpers. */
  private P4kFireModes() {}

  /**
   * Drops the details of fire modes.
   *
   * @param modes the fire modes, or {@code null}
   * @return the modes with their base values alone, or {@code null}
   */
  @Nullable
  public static List<FireMode> baseValues(@Nullable List<FireMode> modes) {
    return modes == null ? null : modes.stream().map(P4kFireModes::baseValues).toList();
  }

  @NotNull
  private static FireMode baseValues(@NotNull FireMode mode) {
    return new FireMode(
        mode.modeIndex(),
        mode.kind(),
        mode.ammunitionRole(),
        mode.pellets(),
        mode.damagePerPellet(),
        mode.fireRate(),
        mode.beam(),
        mode.tool(),
        mode.flightDistance(),
        null);
  }
}
