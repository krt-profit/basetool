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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOfferFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlaceFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a rating threshold excludes (REQ-TRADE-116, REQ-TRADE-125, REQ-TRADE-128). */
class TerminalRulesTest {

  private static final UUID STATION = new UUID(1, 1);
  private static final RouteTerminal ADMIN_OFFICE = terminal(1, STATION);
  private static final RouteTerminal TRADE_DESK = terminal(2, STATION);
  private static final RouteTerminal ELSEWHERE = terminal(3, new UUID(1, 2));
  private static final RouteTerminal UNLINKED = terminal(4, null);

  private static final RouteOfferFilters THRESHOLDS =
      new RouteOfferFilters(false, new BigDecimal("3"), new BigDecimal("3"), null);

  @Test
  void aDangerThresholdExcludesEveryTerminalOfThePlaceOnly() {
    TerminalRules rules = rules(ratings(RatingObject.danger(STATION), "3.5", true));

    assertThat(rules.brokenBy(ADMIN_OFFICE)).containsExactly(StopViolation.DANGER);
    assertThat(rules.brokenBy(TRADE_DESK)).containsExactly(StopViolation.DANGER);
    assertThat(rules.brokenBy(ELSEWHERE)).isEmpty();
    assertThat(rules.brokenBy(UNLINKED)).isEmpty();
  }

  @Test
  void aBugThresholdExcludesTheRatedTerminalOnly() {
    TerminalRules rules = rules(ratings(RatingObject.bugs(ADMIN_OFFICE.id()), "4.0", true));

    assertThat(rules.brokenBy(ADMIN_OFFICE)).containsExactly(StopViolation.BUGS);
    assertThat(rules.brokenBy(TRADE_DESK)).isEmpty();
  }

  @Test
  void tooFewMembersExcludeNothing() {
    TerminalRules rules = rules(ratings(RatingObject.danger(STATION), "5.0", false));

    assertThat(rules.brokenBy(ADMIN_OFFICE)).isEmpty();
  }

  @Test
  void aTerminalInsistedOnStaysAndIsMarked() {
    RouteQuery query = RouteQueries.with(RoutePlaceFilters.DEFAULT).withOffers(THRESHOLDS);
    RouteRatings dangerous = ratings(RatingObject.danger(STATION), "3.5", true);

    assertThat(new TerminalAdmission(query, dangerous).judge(ADMIN_OFFICE).isAdmitted()).isFalse();
    assertThat(
            new TerminalAdmission(query.withForcedTerminalIds(Set.of(ADMIN_OFFICE.id())), dangerous)
                .judge(ADMIN_OFFICE)
                .isAdmitted())
        .isTrue();
  }

  private static TerminalRules rules(RouteRatings ratings) {
    return new TerminalRules(RoutePlaceFilters.DEFAULT, THRESHOLDS, ratings);
  }

  private static RouteRatings ratings(RatingObject object, String value, boolean conclusive) {
    return new RouteRatings(
        Stream.of(
                new RatingAggregate(
                    object, new BigDecimal(value), conclusive ? 3 : 2, conclusive, 0, List.of()))
            .collect(Collectors.toMap(RatingAggregate::object, Function.identity())));
  }

  private static RouteTerminal terminal(int number, @Nullable UUID place) {
    return new RouteTerminal(
        new UUID(0, number),
        null,
        place,
        LocationKind.CITY,
        Set.of(LoadingMode.LOADING_DOCK),
        32,
        true,
        true,
        true);
  }
}
