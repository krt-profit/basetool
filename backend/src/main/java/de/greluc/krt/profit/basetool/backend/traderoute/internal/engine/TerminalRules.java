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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import java.util.Set;
import org.jetbrains.annotations.NotNull;

/** What a request demands of a stop: its place filters and rating thresholds (REQ-TRADE-128). */
public final class TerminalRules {

  private final PlaceRules places;
  private final RatingAdmission thresholds;
  private final RouteRatings ratings;

  /**
   * Reads the rules of a request.
   *
   * @param places the place filters
   * @param offers the rating thresholds
   * @param ratings the aggregates the thresholds are compared with
   */
  public TerminalRules(
      @NotNull RoutePlaceFilters places,
      @NotNull RouteOfferFilters offers,
      @NotNull RouteRatings ratings) {
    this.places = new PlaceRules(places);
    this.thresholds = new RatingAdmission(offers);
    this.ratings = ratings;
  }

  /**
   * Finds what a terminal breaks.
   *
   * @param terminal the terminal
   * @return the filters and thresholds it fails, none when it passes
   */
  @NotNull
  public Set<StopViolation> brokenBy(@NotNull RouteTerminal terminal) {
    Set<StopViolation> broken = places.brokenBy(terminal);
    if (!thresholds.admitsDanger(ratings.dangerAt(terminal))) {
      broken.add(StopViolation.DANGER);
    }
    if (!thresholds.admitsBugs(ratings.bugsOf(terminal.id()))) {
      broken.add(StopViolation.BUGS);
    }
    return broken;
  }
}
