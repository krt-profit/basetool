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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteOffer;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What a member's marks leave of the offers (REQ-TRADE-059). */
class MarkedOffersTest {

  private static final UUID MINE = new UUID(0, 1);
  private static final UUID ORE = new UUID(0, 9);

  private final RouteOffer purchase = offer(TradeSide.PURCHASE, 500);
  private final RouteOffer sale = offer(TradeSide.SALE, null);

  @Test
  void aMarkLeavesWhatTheMemberFoundOnItsSideOnly() {
    assertThat(marked(new RouteMark(MINE, ORE, TradeSide.PURCHASE, 20)))
        .containsExactly(purchase.withScu(20), sale);
    assertThat(marked(new RouteMark(MINE, ORE, TradeSide.SALE, 30)))
        .containsExactly(purchase, sale.withScu(30));
  }

  @Test
  void nothingLeftIsNoOffer() {
    assertThat(marked(new RouteMark(MINE, ORE, TradeSide.PURCHASE, null))).containsExactly(sale);
  }

  @Test
  void aMarkNeverAddsAndTheLowestCounts() {
    assertThat(marked(new RouteMark(MINE, ORE, TradeSide.PURCHASE, 900)))
        .containsExactly(purchase, sale);
    assertThat(
            marked(
                new RouteMark(MINE, ORE, TradeSide.PURCHASE, 40),
                new RouteMark(MINE, ORE, TradeSide.PURCHASE, 10)))
        .containsExactly(purchase.withScu(10), sale);
  }

  private List<RouteOffer> marked(RouteMark... marks) {
    return MarkedOffers.of(List.of(purchase, sale), List.of(marks));
  }

  private static RouteOffer offer(TradeSide side, @Nullable Integer scu) {
    return new RouteOffer(MINE, ORE, side, 100, scu, TradePriceAge.FRESH, true, Instant.EPOCH);
  }
}
