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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import de.greluc.krt.profit.basetool.backend.travel.api.TravelGap;
import org.jetbrains.annotations.NotNull;

/** What a search for the way between two ends comes to: the way or what is missing for one. */
sealed interface WaySearch permits LegPath, WaySearch.Blocked {

  /**
   * No way is known.
   *
   * @param gap what is missing
   */
  record Blocked(@NotNull TravelGap gap) implements WaySearch {}
}
