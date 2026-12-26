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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flown;

import static de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide.PURCHASE;
import static de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide.SALE;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The money of a flight and what is aboard (REQ-TRADE-139, REQ-TRADE-142). */
class FlightLedgerTest {

  private static final UUID ORE = new UUID(1, 1);
  private static final UUID GAS = new UUID(1, 2);

  @Test
  void onlyTickedSalesAreEarnedAndTheRestIsPlanned() {
    List<FlownTrade> jobs =
        List.of(
            done(0, ORE, PURCHASE, 100, 10),
            done(1, ORE, SALE, 60, 15),
            planned(2, ORE, SALE, 40, 20),
            planned(1, GAS, PURCHASE, 30, 5),
            planned(2, GAS, SALE, 30, 9));

    FlightLedger books = FlightLedger.ofAll(jobs, 1, 1);

    assertThat(books.earned()).isEqualTo(60 * 5);
    assertThat(books.planned()).isEqualTo(40 * 10 + 30 * 4);
  }

  @Test
  void whatIsAboardCostsWhatWasPaidForIt() {
    List<FlownTrade> jobs =
        List.of(
            done(0, ORE, PURCHASE, 100, 10),
            done(1, ORE, SALE, 60, 15),
            planned(2, ORE, SALE, 40, 20));

    FlightLedger books = FlightLedger.ofDone(jobs, 1);

    ShipAccount ship = books.ships().getFirst();
    assertThat(ship.aboard()).containsOnlyKeys(ORE);
    assertThat(ship.aboard().get(ORE)).isEqualTo(new ShipAccount.Stock(40, 400));
    assertThat(ship.cash()).isEqualTo(-1_000 + 900);
    assertThat(books.aboardCost()).isEqualTo(400);
  }

  @Test
  void cargoFromTwoStopsCostsItsAverageAndNothingIsLostToRounding() {
    List<FlownTrade> jobs =
        List.of(
            done(0, ORE, PURCHASE, 1, 10),
            done(1, ORE, PURCHASE, 2, 20),
            done(2, ORE, SALE, 1, 30),
            done(3, ORE, SALE, 2, 30));

    FlightLedger books = FlightLedger.ofDone(jobs, 1);

    assertThat(books.earned()).isEqualTo(90 - 50);
    assertThat(books.aboardCost()).isZero();
  }

  @Test
  void aShipSellsBeforeItBuysTheSameAtAStop() {
    List<FlownTrade> jobs =
        List.of(
            done(0, ORE, PURCHASE, 10, 10),
            done(1, ORE, PURCHASE, 10, 50),
            done(1, ORE, SALE, 10, 30));

    assertThat(FlightLedger.ofDone(jobs, 1).earned()).isEqualTo(200);
  }

  @Test
  void aSkippedPurchaseLeavesNothingToSell() {
    List<FlownTrade> jobs =
        List.of(planned(0, ORE, PURCHASE, 100, 10), planned(1, ORE, SALE, 100, 15));

    assertThat(FlightLedger.ofAll(jobs, 1, 0).planned()).isEqualTo(500);
    assertThat(FlightLedger.ofAll(jobs, 1, 1).planned()).isZero();
  }

  @Test
  void everyShipKeepsItsOwnBooks() {
    List<FlownTrade> jobs =
        List.of(
            new FlownTrade(
                new FlownTrade.Key(0, 1, ORE, PURCHASE), 5, 10, new FlownTrade.Actual(5, 10)),
            planned(1, ORE, SALE, 5, 15));

    FlightLedger books = FlightLedger.ofAll(jobs, 2, 0);

    assertThat(books.ships().getFirst().planned().profit()).isZero();
    assertThat(books.ships().getLast().cash()).isEqualTo(-50);
  }

  private static FlownTrade done(int stop, UUID commodity, TradeSide side, int scu, long price) {
    return new FlownTrade(
        new FlownTrade.Key(stop, 0, commodity, side),
        scu,
        price,
        new FlownTrade.Actual(scu, price));
  }

  private static FlownTrade planned(int stop, UUID commodity, TradeSide side, int scu, long price) {
    return new FlownTrade(new FlownTrade.Key(stop, 0, commodity, side), scu, price, null);
  }
}
