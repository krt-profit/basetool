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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A history tells no speed (REQ-TRADE-150). */
class UntimedRouteTest {

  @Test
  void everyTimeIsGoneAndEverythingElseStays() {
    TradeRoute route = new RandomRoutes().route();

    TradeRoute untimed = UntimedRoute.of(route);

    assertThat(untimed.seconds()).isNull();
    assertThat(untimed.profitPerHour()).isNull();
    assertThat(untimed.stops())
        .allMatch(stop -> stop.overheadSeconds() == 0)
        .allMatch(stop -> stop.surchargeSeconds() == 0)
        .allMatch(stop -> stop.loadingSeconds() == 0);
    assertThat(untimed.legs()).allMatch(leg -> leg.seconds() == null && leg.detour() == null);
    assertThat(untimed.ships()).allMatch(share -> share.profitPerHour() == null);
    assertThat(untimed.cautious().profitPerHour()).isNull();
    assertThat(untimed.ships()).allMatch(share -> share.cautious().profitPerHour() == null);
    assertThat(untimed.marks()).isEqualTo(List.of());
    assertThat(untimed.change()).isNull();
    assertThat(untimed)
        .usingRecursiveComparison()
        .ignoringFieldsMatchingRegexes(
            ".*[sS]econds",
            "profitPerHour",
            "ships.profitPerHour",
            "cautious.profitPerHour",
            "ships.cautious.profitPerHour",
            "legs.detour",
            "marks",
            "change")
        .isEqualTo(route);
  }
}
