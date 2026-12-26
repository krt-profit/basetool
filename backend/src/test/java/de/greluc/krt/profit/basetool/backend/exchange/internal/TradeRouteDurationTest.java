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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteDto.ExchangeTradeDurationDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** A client learns why the duration of a route is an estimate (REQ-TRADE-016, REQ-TXCH-005). */
class TradeRouteDurationTest {

  private static final RouteJobShip KNOWN = ship(false, Set.of());

  @Test
  void aRouteOfKnownShipsIsNoEstimate() {
    assertThat(TradeRouteMapper.duration(route(600.0), List.of(KNOWN)))
        .isEqualTo(new ExchangeTradeDurationDto(600L, false, List.of()));
  }

  @Test
  void aSubstituteDriveOfOneShipMakesTheDurationAnEstimate() {
    RouteJobShip substitute = ship(false, Set.of(DriveEstimate.SUBSTITUTE_VALUES));

    assertThat(TradeRouteMapper.duration(route(600.0), List.of(KNOWN, substitute)))
        .isEqualTo(new ExchangeTradeDurationDto(600L, true, List.of("SUBSTITUTE_VALUES")));
  }

  @Test
  void aHoldTakenFromTheTypeMakesTheDurationAnEstimate() {
    assertThat(TradeRouteMapper.duration(route(600.0), List.of(ship(true, Set.of()))))
        .isEqualTo(new ExchangeTradeDurationDto(600L, true, List.of("CARGO_GRID_CAPACITY")));
  }

  @Test
  void anUnknownDurationStaysUnknownWhateverTheShips() {
    RouteJobShip substitute = ship(true, Set.of(DriveEstimate.SUBSTITUTE_VALUES));

    assertThat(TradeRouteMapper.duration(route(null), List.of(substitute)))
        .isEqualTo(new ExchangeTradeDurationDto(null, false, List.of()));
  }

  @NotNull
  private static RouteJobShip ship(boolean scuEstimated, @NotNull Set<DriveEstimate> estimates) {
    RouteShipDrive drive =
        new RouteShipDrive(
            new UUID(1, 2),
            DriveSource.FACTORY,
            false,
            estimates,
            new QuantumDrive(1e8, 1e8, 1e6, 1e6, 10, 5),
            null);
    return new RouteJobShip(
        new UUID(1, 1), null, 64, new RouteShipValues(64, List.of(), scuEstimated, drive), null);
  }

  @NotNull
  private static TradeRoute route(@Nullable Double seconds) {
    return new TradeRoute(
        "Route",
        BigDecimal.TEN,
        seconds,
        null,
        BigDecimal.ONE,
        BigDecimal.TEN,
        null,
        null,
        false,
        false,
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        List.of(),
        Set.of(),
        Set.of(),
        null);
  }
}
