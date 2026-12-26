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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The code of a shared loadout and what it is compared with. No rule refuses its text before the lookup, so that a malformed
 * code costs a token and answers like an unknown one (REQ-TRADE-090).
 *
 * @param code the code as the member typed it
 * @param basisLoadoutId an own loadout to compare with, or {@code null} for none
 */
public record SharedLoadoutRequest(@Nullable String code, @Nullable UUID basisLoadoutId) {

  /**
   * Names the type without the code (REQ-TRADE-089).
   *
   * @return a fixed text
   */
  @Override
  public @NotNull String toString() {
    return "SharedLoadoutRequest[***]";
  }
}
