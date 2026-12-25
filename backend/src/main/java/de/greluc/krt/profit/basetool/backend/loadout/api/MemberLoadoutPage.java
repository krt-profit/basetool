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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One page of a member's loadouts.
 *
 * @param loadouts the loadouts, in ascending order of their ids
 * @param more whether another one follows the last
 */
public record MemberLoadoutPage(@NotNull @Unmodifiable List<MemberLoadout> loadouts, boolean more) {

  /**
   * Copies the loadouts.
   *
   * @param loadouts the loadouts
   * @param more whether another one follows
   */
  public MemberLoadoutPage {
    loadouts = List.copyOf(loadouts);
  }
}
