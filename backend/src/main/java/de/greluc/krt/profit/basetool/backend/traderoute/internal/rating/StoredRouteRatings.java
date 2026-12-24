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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.rating;

import de.greluc.krt.profit.basetool.backend.patchchange.api.LatestPatchChange;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteRatingSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Aggregates the stored reports for the route data (REQ-TRADE-127). */
@Component
@RequiredArgsConstructor
class StoredRouteRatings implements RouteRatingSource {

  private final StopRatingRepository reports;
  private final LatestPatchChange patches;
  private final TradeRouteProperties properties;

  @Override
  public @NotNull RouteRatings at(@NotNull Instant now) {
    Instant hour = now.truncatedTo(ChronoUnit.HOURS);
    RatingLife life =
        new RatingLife(properties.ratings(), hour, patches.liveSince(now).orElse(null));
    List<RatingReport> counting =
        reports.findReported(hour).stream()
            .filter(report -> life.counts(report.getScale(), report.getReportedAt()))
            .map(report ->
                new RatingReport(
                    report.getUserId(),
                    report.object(),
                    report.getRating(),
                    report.getReportedAt(),
                    life.weight(report.getScale(), report.getReportedAt())))
            .toList();
    return new RatingAggregation(properties.ratings().minMembers()).of(counting, hour);
  }
}
