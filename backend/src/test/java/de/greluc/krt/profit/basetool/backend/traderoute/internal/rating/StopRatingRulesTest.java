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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingObject;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteCatalogue;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Tests which places and terminals a member can rate (REQ-TRADE-116). */
class StopRatingRulesTest {

  private static final UUID PORT = UUID.randomUUID();
  private static final UUID CITY = UUID.randomUUID();

  private final StopRatingRules rules = rulesOf(PORT, PORT, CITY, null);

  @Test
  void thePlacesOfTheTerminalsAreListedOnce() {
    assertThat(rules.places()).containsExactlyInAnyOrder(PORT, CITY);
  }

  @Test
  void aReportIsTakenForAListedPlaceOnly() {
    assertThatCode(() -> rules.require(RatingObject.danger(CITY))).doesNotThrowAnyException();

    RatingObject jumpPoint = RatingObject.danger(UUID.randomUUID());
    assertThatThrownBy(() -> rules.require(jumpPoint))
        .isInstanceOf(TradeRouteProblemException.class);
  }

  @Test
  void aReportIsTakenForAListedTerminalOnly() {
    UUID known = rules.catalogue().terminals().keySet().iterator().next();
    UUID oreSales = UUID.randomUUID();

    assertThat(rules.terminalsAmong(Set.of(known, oreSales))).containsExactly(known);
    assertThatCode(() -> rules.require(RatingObject.bugs(known))).doesNotThrowAnyException();
    RatingObject unknown = RatingObject.bugs(oreSales);
    assertThatThrownBy(() -> rules.require(unknown))
        .isInstanceOf(TradeRouteProblemException.class);
  }

  private static StopRatingRules rulesOf(@Nullable UUID... places) {
    Map<UUID, RouteTerminal> terminals =
        Arrays.stream(places)
            .map(StopRatingRulesTest::terminalAt)
            .collect(Collectors.toMap(RouteTerminal::id, Function.identity()));
    RouteCatalogue world = new RouteWorld().data().catalogue();
    return new StopRatingRules(
        new RouteCatalogue(Set.of(), terminals, Set.of(), Map.of(), world.loading(), List.of()));
  }

  private static RouteTerminal terminalAt(@Nullable UUID place) {
    return new RouteTerminal(
        UUID.randomUUID(), null, place, LocationKind.CITY, Set.of(), 32, true, true, true);
  }
}
