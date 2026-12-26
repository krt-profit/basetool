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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/** Knows how many members report on an object at present (REQ-TRADE-125). */
@FunctionalInterface
public interface RatingReporters {

  /**
   * Reads what may be shown of the aggregates of some objects.
   *
   * @param objects the objects
   * @return what to leave of an aggregate about one of them
   */
  @NotNull
  RatingCut cutFor(@NotNull Set<RatingObject> objects);
}
