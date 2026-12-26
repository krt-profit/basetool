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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import java.util.Set;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;

/** Knows for which objects enough members report at present (REQ-TRADE-125). */
@FunctionalInterface
public interface RatingReporters {

  /**
   * Judges the aggregates of some objects.
   *
   * @param objects the objects
   * @return whether an aggregate about one of them may be shown
   */
  @NotNull
  Predicate<RatingAggregate> enoughFor(@NotNull Set<RatingObject> objects);
}
