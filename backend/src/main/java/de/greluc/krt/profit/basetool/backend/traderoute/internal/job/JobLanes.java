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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** The lanes of this replica (REQ-TRADE-042). */
@Component
class JobLanes {

  private static final int SHORT_SLOTS = 2;
  private static final int SHORT_SLOTS_OF_EXCHANGE = 1;
  private static final int LONG_SLOTS = 1;
  private static final int FAST_SLOTS = 2;

  private final Map<LaneKind, JobLane> lanes = new EnumMap<>(LaneKind.class);

  /**
   * Creates the lanes.
   *
   * @param properties how many jobs may wait in each
   */
  JobLanes(@NotNull TradeRouteProperties properties) {
    TradeRouteProperties.Jobs jobs = properties.jobs();
    lanes.put(
        LaneKind.SHORT_SEARCH,
        new JobLane(
            "route-search",
            new JobLane.Rules(
                SHORT_SLOTS, jobs.shortQueue(), SHORT_SLOTS_OF_EXCHANGE, false, true)));
    lanes.put(
        LaneKind.LONG_SEARCH,
        new JobLane(
            "route-long-search",
            new JobLane.Rules(LONG_SLOTS, jobs.longQueue(), Integer.MAX_VALUE, true, true)));
    lanes.put(
        LaneKind.FAST,
        new JobLane(
            "route-edit",
            new JobLane.Rules(FAST_SLOTS, jobs.fastQueue(), Integer.MAX_VALUE, false, false)));
  }

  /**
   * Takes a job on.
   *
   * @param kind the lane
   * @param owner whose job it is
   * @return its place
   * @throws TradeRouteProblemException when the lane has no room
   */
  @NotNull
  JobLane.Place take(@NotNull LaneKind kind, @NotNull JobOwner owner) {
    return Objects.requireNonNull(lanes.get(kind)).take(owner).orElseThrow(kind::refuse);
  }

  /** Interrupts every job and drops the waiting ones. */
  void close() {
    lanes.values().forEach(JobLane::close);
  }
}
