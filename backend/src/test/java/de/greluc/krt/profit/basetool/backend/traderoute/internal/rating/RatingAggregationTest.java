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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.support.BoundProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingShare;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteProperties;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the members' reports add up to (REQ-TRADE-124 to REQ-TRADE-126). */
class RatingAggregationTest {

  private static final Instant NOW = Instant.parse("2954-06-15T12:00:00Z");
  private static final UUID ONE = new UUID(0, 1);
  private static final UUID TWO = new UUID(0, 2);
  private static final RatingObject PLACE = RatingObject.danger(new UUID(1, 1));
  private static final RatingObject ORE =
      RatingObject.availability(new UUID(1, 2), new UUID(1, 3), TradeSide.PURCHASE);

  private final RatingAggregation aggregation =
      new RatingAggregation(new TradeRouteProperties.MinMembers(1, 1));

  @Test
  void tenReportsOfOneMemberWeighLikeOneReportOfAnother() {
    List<RatingReport> reports = new ArrayList<>();
    for (int day = 0; day < 10; day++) {
      reports.add(report(ONE, PLACE, 5, day, 1));
    }
    reports.add(report(TWO, PLACE, 1, 0, 1));

    RatingAggregate rating = rate(PLACE, reports);

    assertThat(rating.value()).isEqualByComparingTo("3.0");
    assertThat(rating.members()).isEqualTo(2);
  }

  @Test
  void aMembersValueIsTheMeanOfTheirReportsByWeight() {
    RatingAggregate rating =
        rate(PLACE, List.of(report(ONE, PLACE, 5, 0, 1), report(ONE, PLACE, 2, 14, 0.5)));

    assertThat(rating.value()).isEqualByComparingTo("4.0");
    assertThat(rating.members()).isEqualTo(1);
    assertThat(shareOf(rating, 5)).isEqualByComparingTo("67");
    assertThat(shareOf(rating, 2)).isEqualByComparingTo("33");
    assertThat(shareOf(rating, 1)).isEqualByComparingTo("0");
  }

  @Test
  void aMemberWeighsLikeTheirNewestReport() {
    RatingAggregate rating =
        rate(
            PLACE,
            List.of(
                report(ONE, PLACE, 5, 0, 1),
                report(ONE, PLACE, 5, 28, 0.25),
                report(TWO, PLACE, 1, 14, 0.5)));

    assertThat(rating.value()).isEqualByComparingTo("3.7");
    assertThat(shareOf(rating, 1)).isEqualByComparingTo("33");
  }

  @Test
  void everyScaleHasAnAggregateFromThreeMembersOnAndItsDistributionFromFive() {
    RatingAggregation limited =
        new RatingAggregation(
            BoundProperties.defaults(TradeRouteProperties.class).ratings().minMembers());
    List<RatingObject> objects = List.of(PLACE, RatingObject.bugs(new UUID(1, 2)), ORE);
    List<RatingReport> reports = new ArrayList<>();
    List<Integer> withValue = new ArrayList<>();
    List<Integer> withDistribution = new ArrayList<>();

    for (int members = 1; members <= 6; members++) {
      for (RatingObject object : objects) {
        int value = object.scale().steps().getFirst();
        reports.add(report(new UUID(0, members), object, value, 0, 1));
        reports.add(report(new UUID(0, members), object, value, 1, 1));
      }
      Map<RatingObject, RatingAggregate> found = limited.of(reports, NOW).byObject();
      for (RatingAggregate rating : found.values()) {
        assertThat(rating.members()).isEqualTo(members);
        withValue.add(members);
        if (rating.distribution() != null) {
          withDistribution.add(members);
        }
      }
    }

    assertThat(withValue).containsExactly(3, 3, 3, 4, 4, 4, 5, 5, 5, 6, 6, 6);
    assertThat(withDistribution).containsExactly(5, 5, 5, 6, 6, 6);
  }

  @Test
  void availabilityIsAReliabilityInWholePercent() {
    RatingAggregate rating =
        rate(
            ORE,
            List.of(
                report(ONE, ORE, 100, 0, 1),
                report(TWO, ORE, 50, 0, 1),
                report(new UUID(0, 3), ORE, 0, 0, 0.5)));

    assertThat(rating.value()).isEqualTo(new BigDecimal("60"));
    assertThat(rating.distribution())
        .containsExactly(
            new RatingShare(100, new BigDecimal("40")),
            new RatingShare(50, new BigDecimal("40")),
            new RatingShare(0, new BigDecimal("20")));
  }

  @Test
  void theAgeCountsCalendarDaysInUtc() {
    RatingReport lateYesterday =
        new RatingReport(ONE, PLACE, 3, Instant.parse("2954-06-14T23:59:00Z"), 1);
    RatingReport earlyToday =
        new RatingReport(ONE, PLACE, 3, Instant.parse("2954-06-15T00:01:00Z"), 1);

    assertThat(rate(PLACE, List.of(lateYesterday)).ageDays()).isEqualTo(1);
    assertThat(rate(PLACE, List.of(lateYesterday, earlyToday)).ageDays()).isZero();
  }

  private RatingAggregate rate(RatingObject object, List<RatingReport> reports) {
    RouteRatings ratings = aggregation.of(reports, NOW);
    return Objects.requireNonNull(ratings.byObject().get(object));
  }

  private static BigDecimal shareOf(RatingAggregate rating, int value) {
    return Objects.requireNonNull(rating.distribution()).stream()
        .filter(share -> share.value() == value)
        .findFirst()
        .orElseThrow()
        .percent();
  }

  private static RatingReport report(
      UUID member, RatingObject object, int value, int daysOld, double weight) {
    return new RatingReport(member, object, value, NOW.minus(Duration.ofDays(daysOld)), weight);
  }
}
