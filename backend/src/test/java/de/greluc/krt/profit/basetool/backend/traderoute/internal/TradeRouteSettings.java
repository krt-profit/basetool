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

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import java.time.Duration;

/** The module's default settings with a single one changed. */
public final class TradeRouteSettings {

  private TradeRouteSettings() {}

  /**
   * Changes the search limit.
   *
   * @param stops the most stops a search plans
   * @return the settings
   */
  static TradeRouteProperties withSearchLimit(int stops) {
    return withLimits(stops, BoundProperties.defaults(TradeRouteProperties.class).limits().route());
  }

  /**
   * Changes both limits.
   *
   * @param search the most stops a search plans
   * @param route the most stops an edited route has
   * @return the settings
   */
  public static TradeRouteProperties withLimits(int search, int route) {
    TradeRouteProperties defaults = BoundProperties.defaults(TradeRouteProperties.class);
    return new TradeRouteProperties(
        new TradeRouteProperties.StopLimits(search, route),
        defaults.availability(),
        defaults.snapshot(),
        defaults.time(),
        defaults.search(),
        defaults.jobs(),
        defaults.deviation(),
        defaults.ratings(),
        defaults.flight(),
        defaults.edit());
  }

  /**
   * Changes the deadline of a job.
   *
   * @param deadline how long a computation may take
   * @return the settings
   */
  public static TradeRouteProperties withDeadline(Duration deadline) {
    TradeRouteProperties defaults = BoundProperties.defaults(TradeRouteProperties.class);
    TradeRouteProperties.Jobs jobs = defaults.jobs();
    return new TradeRouteProperties(
        defaults.limits(),
        defaults.availability(),
        defaults.snapshot(),
        defaults.time(),
        defaults.search(),
        new TradeRouteProperties.Jobs(
            deadline,
            jobs.budget(),
            jobs.shortQueue(),
            jobs.longQueue(),
            jobs.fastQueue(),
            jobs.kept(),
            jobs.redisEnabled()),
        defaults.deviation(),
        defaults.ratings(),
        defaults.flight(),
        defaults.edit());
  }
}
