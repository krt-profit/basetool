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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobStatus;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteTrade;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Which aggregates an answer keeps (REQ-TRADE-125). */
class RatingDisclosureTest {

  private static final RatingDisclosure NOTHING = new RatingDisclosure(_ -> _ -> null);
  private static final RatingDisclosure EVERYTHING = new RatingDisclosure(_ -> rating -> rating);

  private final TradeRoute route = violated(new RandomRoutes().route());

  @Test
  void aRouteKeepsWhatEnoughMembersReport() {
    assertThat(EVERYTHING.of(route, RatedAnswers::route)).isEqualTo(route);
  }

  @Test
  void aRouteLosesEveryOtherAggregateWithTheViolationItCaused_andNothingElse() {
    TradeRoute shown = NOTHING.of(route, RatedAnswers::route);

    assertThat(shown.stops())
        .hasSameSizeAs(route.stops())
        .allSatisfy(RatingDisclosureTest::holdsNoRating);
    assertThat(shown.stops().getFirst().trades()).hasSameSizeAs(route.stops().getFirst().trades());
    assertThat(shown.withStops(route.stops())).isEqualTo(route);
  }

  @Test
  void aRouteKeepsAValueAndItsViolationWithoutTheDistribution() {
    RatingDisclosure valuesOnly =
        new RatingDisclosure(_ -> rating -> rating.withDistribution(null));

    TradeRoute shown = valuesOnly.of(route, RatedAnswers::route);

    assertThat(ratingsOf(shown))
        .isNotEmpty()
        .isEqualTo(ratingsOf(route).stream().map(rating -> rating.withDistribution(null)).toList());
    assertThat(shown.stops())
        .allSatisfy(stop ->
            assertThat(stop.violations()).contains(StopViolation.DANGER, StopViolation.BUGS));
    assertThat(shown.withStops(route.stops())).isEqualTo(route);
  }

  @Test
  void eachAggregateIsJudgedByItself() {
    RatingObject kept = Objects.requireNonNull(route.stops().getFirst().danger()).object();
    RatingDisclosure one =
        new RatingDisclosure(_ -> rating -> rating.object().equals(kept) ? rating : null);

    TradeRouteStop first = one.of(route, RatedAnswers::route).stops().getFirst();

    assertThat(first.danger()).isEqualTo(route.stops().getFirst().danger());
    assertThat(first.bugs()).isNull();
    assertThat(first.violations()).containsExactly(StopViolation.DANGER);
  }

  @Test
  void aJobLosesThemInItsRoutesAndInEveryListOfCandidates() {
    TradeRouteCandidate candidate = candidate();
    TradeRouteResult found =
        TradeRouteResult.ofRoutes("data", Instant.EPOCH, List.of(route))
            .withCandidates(
                new TradeRouteCandidates(
                    null, List.of(candidate), List.of(candidate), List.of(candidate)));

    TradeRouteResult shown =
        Objects.requireNonNull(NOTHING.of(job(found), RatedAnswers::job).result());

    assertThat(shown.routes().getFirst().stops()).allSatisfy(RatingDisclosureTest::holdsNoRating);
    TradeRouteCandidates offered = Objects.requireNonNull(shown.candidates());
    for (List<TradeRouteCandidate> list :
        List.of(
            offered.upToHere(),
            Objects.requireNonNull(offered.withOnwardFlight()),
            offered.forced())) {
      assertThat(list)
          .singleElement()
          .satisfies(shownCandidate -> holdsNoRating(shownCandidate.stop()));
    }
  }

  @Test
  void aJobWithoutAResultStaysAsItIs() {
    RouteJob waiting = job(null);

    assertThat(NOTHING.of(waiting, RatedAnswers::job)).isSameAs(waiting);
  }

  private static List<RatingAggregate> ratingsOf(TradeRoute rated) {
    return rated.stops().stream()
        .flatMap(stop ->
            Stream.concat(
                Stream.of(stop.danger(), stop.bugs()),
                stop.trades().stream().map(TradeRouteTrade::availability)))
        .filter(Objects::nonNull)
        .toList();
  }

  private static void holdsNoRating(TradeRouteStop stop) {
    assertThat(stop.danger()).isNull();
    assertThat(stop.bugs()).isNull();
    assertThat(stop.violations()).doesNotContain(StopViolation.DANGER, StopViolation.BUGS);
    assertThat(stop.trades()).allSatisfy(trade -> assertThat(trade.availability()).isNull());
  }

  private static TradeRoute violated(TradeRoute made) {
    return made.withStops(
        made.stops().stream()
            .map(stop -> stop.withViolations(Set.of(StopViolation.DANGER, StopViolation.BUGS)))
            .toList());
  }

  private TradeRouteCandidate candidate() {
    TradeRouteFigures figures = new TradeRouteFigures(BigDecimal.TEN, null, null, List.of());
    return new TradeRouteCandidate(
        route.stops().getFirst(), 1, figures, false, true, null, List.of(), List.of(), 0, false);
  }

  private static RouteJob job(TradeRouteResult result) {
    return new RouteJob(
        UUID.randomUUID(),
        RouteJobKind.CANDIDATES,
        RouteJobStatus.COMPLETED,
        Instant.EPOCH,
        null,
        null,
        60,
        RouteWorld.request(3, true),
        List.of(),
        0,
        0,
        0,
        result,
        MemberHoldings.NONE,
        false);
  }
}
