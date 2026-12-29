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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelEstimate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What the mark of an estimate tells a reader who does not see every drive (REQ-TRADE-104). */
class TradeRouteTest {

  private static final RouteShipDrive DRIVE = RouteShipDrive.of(TestDrives.known(TestDrives.TS_2));
  private static final RouteJobShip OPEN = ship(false, DRIVE);
  private static final RouteJobShip CONCEALED = ship(false, null);

  @Test
  void aRouteStoredWithoutASafetyMarginEarnsAsMuchWithIt() {
    TradeRoute stored = route(false, Set.of());
    assertThat(stored.cautious())
        .isEqualTo(new CautiousEarnings(BigDecimal.ONE, BigDecimal.TWO, BigDecimal.ONE));
    TradeRouteFigures figures = TradeRouteFigures.of(stored);
    assertThat(figures.cautiousProfitPerShip()).containsExactly(BigDecimal.ONE);
  }

  @Test
  void anEstimateNobodyTellsTheReasonOfIsNotMarked() {
    assertThat(route(true, Set.of()).toldWith(List.of(OPEN, CONCEALED)).estimated()).isFalse();
    assertThat(route(false, Set.of()).toldWith(List.of(CONCEALED)).estimated()).isFalse();
  }

  @Test
  void anEstimateWithAReasonInTheAnswerStaysMarked() {
    assertThat(
            route(true, Set.of(TravelEstimate.SURFACE_ARC))
                .toldWith(List.of(CONCEALED))
                .estimated())
        .isTrue();
    assertThat(route(true, Set.of()).toldWith(List.of(CONCEALED, ship(true, DRIVE))).estimated())
        .isTrue();
  }

  @Test
  void whereEveryDriveIsToldTheMarkStays() {
    assertThat(route(true, Set.of()).toldWith(List.of(OPEN)).estimated()).isTrue();
  }

  @Test
  void aJobMarksNoEstimateItsShipsConceal() {
    assertThat(estimatedIn(List.of(CONCEALED))).isFalse();
    assertThat(estimatedIn(List.of(OPEN))).isTrue();
  }

  private static boolean estimatedIn(@NotNull List<RouteJobShip> ships) {
    return new RouteJob(
            UUID.randomUUID(),
            RouteJobKind.CHECK,
            RouteJobStatus.COMPLETED,
            Instant.EPOCH,
            Instant.EPOCH,
            Instant.EPOCH,
            60,
            JobsForSaving.REQUEST,
            ships,
            0,
            0,
            0,
            TradeRouteResult.ofRoutes("data", null, List.of(route(true, Set.of()))),
            MemberHoldings.NONE,
            false)
        .result()
        .routes()
        .getFirst()
        .estimated();
  }

  private static @NotNull RouteJobShip ship(boolean scuEstimated, @Nullable RouteShipDrive drive) {
    return new RouteJobShip(
        UUID.randomUUID(),
        null,
        64,
        new RouteShipValues(64, List.of(1), scuEstimated, drive),
        null);
  }

  private static @NotNull TradeRoute route(boolean estimated, @NotNull Set<TravelEstimate> onLeg) {
    return new TradeRoute(
        "A - C",
        BigDecimal.ONE,
        60.0,
        BigDecimal.ONE,
        BigDecimal.ONE,
        BigDecimal.TWO,
        null,
        null,
        null,
        estimated,
        false,
        List.of(),
        List.of(new TradeRouteLeg(60.0, 1.0, null, onLeg, List.of(), List.of(), null)),
        List.of(),
        List.of(
            new TradeRouteShare(
                OPEN.shipTypeId(),
                BigDecimal.ONE,
                BigDecimal.TWO,
                BigDecimal.ONE,
                BigDecimal.ONE,
                null)),
        List.of(),
        Set.of(),
        Set.of(),
        null);
  }
}
