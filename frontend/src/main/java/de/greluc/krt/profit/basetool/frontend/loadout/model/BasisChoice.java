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

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What the member compares the loadout on view with (REQ-LCALC-008).
 *
 * @param basis the kind of basis
 * @param loadoutId the stored loadout, exactly for {@link LoadoutBasis#LOADOUT}
 */
public record BasisChoice(@NotNull LoadoutBasis basis, @Nullable UUID loadoutId) {

  /** The default loadout, which every comparison starts with. */
  public static final BasisChoice PRESET = new BasisChoice(LoadoutBasis.DEFAULT, null);

  /**
   * Reads the value of an option of the page.
   *
   * @param value the id of a stored loadout, or the name of another basis
   * @return the choice
   * @throws IllegalArgumentException when the value is neither
   */
  @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
  public static @NotNull BasisChoice of(@NotNull String value) {
    return value.equals(LoadoutBasis.DEFAULT.name())
            || value.equals(LoadoutBasis.WITHOUT_QUALITY.name())
        ? new BasisChoice(LoadoutBasis.valueOf(value), null)
        : new BasisChoice(LoadoutBasis.LOADOUT, UUID.fromString(value));
  }

  /**
   * Returns the value of the option.
   *
   * @return what {@link #of} reads
   */
  public @NotNull String value() {
    return loadoutId == null ? basis.name() : loadoutId.toString();
  }
}
