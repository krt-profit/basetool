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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** The unit the delay of a {@link WeaponSequenceStep} is stated in. */
public enum WeaponDelayUnit {
  /** Discharges per minute. */
  RPM,
  /** Seconds per discharge. */
  SECONDS;

  /** The units by their name in the catalogue. */
  private static final Map<String, WeaponDelayUnit> BY_NAME =
      Map.of("RPM", RPM, "Seconds", SECONDS);

  /**
   * Resolves the catalogue's name of a unit.
   *
   * @param name the name, or {@code null}
   * @return the unit, or {@code null} for an unknown or no name
   */
  @Nullable
  public static WeaponDelayUnit ofName(@Nullable String name) {
    return name == null ? null : BY_NAME.get(name);
  }
}
