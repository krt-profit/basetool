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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.api.ExchangeProblemException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;
import org.jetbrains.annotations.NotNull;

/** Names a missing trade route by the code of its kind (REQ-TXCH-021). */
@UtilityClass
class TradeRouteLookups {

  /**
   * Looks for a saved route.
   *
   * @param lookup the lookup
   * @param <T> what it finds
   * @return what it found
   * @throws ExchangeProblemException when the member has no such saved route
   */
  static <T> @NotNull T saved(@NotNull Supplier<@NotNull T> lookup) {
    return found(lookup, ExchangeProblemException::tradeRouteNotFound);
  }

  /**
   * Looks for a shared route.
   *
   * @param lookup the lookup
   * @param <T> what it finds
   * @return what it found
   * @throws ExchangeProblemException when the code opens no route
   */
  static <T> @NotNull T shared(@NotNull Supplier<@NotNull T> lookup) {
    return found(lookup, ExchangeProblemException::tradeRouteShareNotFound);
  }

  /**
   * Looks for something of the member's flights.
   *
   * @param lookup the lookup
   * @param <T> what it finds
   * @return what it found
   * @throws TradeRouteProblemException when the member has no such flight
   */
  static <T> @NotNull T flight(@NotNull Supplier<@NotNull T> lookup) {
    return found(
        lookup,
        () ->
            new TradeRouteProblemException(
                TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT, "error.traderoute.flight.none"));
  }

  private static <T> @NotNull T found(
      @NotNull Supplier<@NotNull T> lookup, @NotNull Supplier<? extends RuntimeException> missing) {
    try {
      return lookup.get();
    } catch (NotFoundException _) {
      throw missing.get();
    }
  }
}
