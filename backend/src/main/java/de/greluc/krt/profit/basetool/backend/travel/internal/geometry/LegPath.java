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

import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/**
 * The way between two ends.
 *
 * @param points its points in flying order
 * @param sections the way between each two points
 * @param estimates why it is an estimate
 */
record LegPath(
    @NotNull List<PathPoint> points,
    @NotNull List<PathSection> sections,
    @NotNull Set<TravelEstimate> estimates) {

  /**
   * Builds the way of a single section.
   *
   * @param from where it starts
   * @param to where it leads
   * @param section the section
   * @param estimates why it is an estimate
   * @return the way
   */
  @NotNull
  static LegPath direct(
      @NotNull LegEnd from,
      @NotNull LegEnd to,
      @NotNull PathSection section,
      @NotNull Set<TravelEstimate> estimates) {
    return new LegPath(List.of(from.point(), to.point()), List.of(section), estimates);
  }
}
