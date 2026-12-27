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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePriceAge;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The price a route is planned with (REQ-TRADE-200). */
class RouteOfferTest {

  @ParameterizedTest(name = "{0} at {1} with {2} %")
  @CsvSource({
    "PURCHASE, 7221400, 5, 7582470",
    "SALE, 10300000, 5, 9785000",
    "PURCHASE, 8219201, 5, 8630162",
    "SALE, 9575001, 5, 9096250",
    "PURCHASE, 101, 25, 127",
    "SALE, 101, 25, 75",
    "PURCHASE, 101, 0, 101",
    "SALE, 101, 0, 101"
  })
  @DisplayName("a purchase is rounded up and a sale down to the hundredth of an aUEC")
  void aMarginNeverRoundsInTheMembersFavour(
      TradeSide side, long price, int percent, long cautious) {
    RouteOffer offer =
        new RouteOffer(
            new UUID(0, 1),
            new UUID(0, 2),
            side,
            price,
            500,
            TradePriceAge.FRESH,
            true,
            Instant.EPOCH);

    assertThat(offer.withSafetyMargin(percent))
        .returns(price, RouteOffer::price)
        .returns(cautious, RouteOffer::cautiousPrice)
        .returns(price, RouteOffer::lastPrice);
  }
}
