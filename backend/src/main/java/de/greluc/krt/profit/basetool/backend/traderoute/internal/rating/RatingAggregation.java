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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingScale;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingShare;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;

/**
 * Adds the members' reports up, one vote per member (REQ-TRADE-124 to REQ-TRADE-126). Equal reports
 * in equal order give equal aggregates.
 *
 * @param minMembers from how many members on an object has an aggregate, and that a distribution
 */
record RatingAggregation(@NotNull TradeRouteProperties.MinMembers minMembers) {

  private static final int PERCENT = 100;

  /**
   * Aggregates every object enough members reported on.
   *
   * @param reports the counting reports
   * @param at the time the aggregates stand for
   * @return the aggregates
   */
  @NotNull
  RouteRatings of(@NotNull List<RatingReport> reports, @NotNull Instant at) {
    Map<RatingObject, List<RatingReport>> byObject =
        reports.stream()
            .collect(
                Collectors.groupingBy(
                    RatingReport::object, LinkedHashMap::new, Collectors.toList()));
    return new RouteRatings(
        byObject.entrySet().stream()
            .filter(entry -> isEnough(entry.getValue()))
            .collect(
                Collectors.toMap(
                    Map.Entry::getKey, entry -> aggregate(entry.getKey(), entry.getValue(), at))));
  }

  private boolean isEnough(@NotNull List<RatingReport> reports) {
    return minMembers.allowValue(reports.stream().map(RatingReport::memberId).distinct().count());
  }

  @NotNull
  private RatingAggregate aggregate(
      @NotNull RatingObject object, @NotNull List<RatingReport> reports, @NotNull Instant at) {
    Map<UUID, List<RatingReport>> byMember =
        reports.stream()
            .collect(
                Collectors.groupingBy(
                    RatingReport::memberId, LinkedHashMap::new, Collectors.toList()));
    List<MemberVote> votes = byMember.values().stream().map(MemberVote::of).toList();
    double total = votes.stream().mapToDouble(MemberVote::weight).sum();
    double mean = votes.stream().mapToDouble(vote -> vote.weight() * vote.value()).sum() / total;
    return new RatingAggregate(
        object,
        rounded(mean, object.scale() == RatingScale.AVAILABILITY ? 0 : 1),
        votes.size(),
        ageInDays(reports, at),
        minMembers.allowDistribution(votes.size())
            ? distribution(object.scale(), votes, total)
            : null);
  }

  @NotNull
  private static List<RatingShare> distribution(
      @NotNull RatingScale scale, @NotNull List<MemberVote> votes, double total) {
    return scale.steps().stream()
        .map(step -> new RatingShare(step, rounded(PERCENT * weightOf(step, votes) / total, 0)))
        .toList();
  }

  private static double weightOf(int step, @NotNull List<MemberVote> votes) {
    return votes.stream().mapToDouble(vote -> vote.shares().getOrDefault(step, 0.0)).sum();
  }

  private static int ageInDays(@NotNull List<RatingReport> reports, @NotNull Instant at) {
    Instant newest =
        reports.stream().map(RatingReport::reportedAt).max(Instant::compareTo).orElseThrow();
    return Math.toIntExact(
        ChronoUnit.DAYS.between(
            newest.atZone(ZoneOffset.UTC).toLocalDate(), at.atZone(ZoneOffset.UTC).toLocalDate()));
  }

  @NotNull
  private static BigDecimal rounded(double value, int decimals) {
    return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP);
  }
}
