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

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Asks for the loadout a code opens. The text of the record masks the code.
 *
 * @param code the code as the address carries it
 * @param basisLoadoutId an own loadout to compare with, or {@code null} for none
 */
@DtoMirror
public record SharedLoadoutRequest(@NotNull String code, @Nullable UUID basisLoadoutId) {

  /**
   * Leaves the code out.
   *
   * @return the masked text
   */
  @Override
  public @NotNull String toString() {
    return "SharedLoadoutRequest[]";
  }
}
