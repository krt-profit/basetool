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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.mission.api.RouteUnit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberHoldings;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteWorld;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobRoute;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** What a mission stores of a computed route (REQ-TRADE-099, REQ-TRADE-104). */
class FleetPlanTest {

  private static final UUID UNIT = UUID.randomUUID();
  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final UUID ITEM = UUID.randomUUID();
  private static final RouteShipDrive CHOSEN =
      RouteShipDrive.of(TestDrives.known(TestDrives.HURACAN));

  private final FleetShip computedFor = ship(drive(TestDrives.TS_2, true));

  @Test
  void behindAChosenDriveNothingIsLeftOfTheShipThePlanWasComputedWith() {
    FleetShip today = ship(drive(TestDrives.BEACON, false));
    RouteShipEntry entry = computedFor.entry(5L, 3, UUID.randomUUID());

    FleetPlan plan = plan(entry, CHOSEN, today);

    assertThat(plan.content().getRequest().ships())
        .containsExactly(entry.withValues(entry.values().withDrive(null)));
    assertThat(plan.content().getShips()).containsExactly(planned(CHOSEN));
    assertThat(plan.fleet()).containsExactly(today.member(entry));
  }

  @Test
  void aShipThatFliesAlikeIsStoredWithItsOwnMarks() {
    FleetShip today = ship(drive(TestDrives.TS_2, false));
    RouteShipEntry entry = computedFor.entry(null, 0, null);

    FleetPlan plan = plan(entry, computedFor.values().drive(), today);

    assertThat(plan.content().getRequest().ships())
        .containsExactly(entry.withValues(today.values()));
    assertThat(plan.content().getShips()).containsExactly(planned(today.values().drive()));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void theHoldIsMarkedAsEstimatedAsTheShipOfTodayHasIt(boolean isChosen) {
    UUID item = isChosen ? UUID.randomUUID() : null;
    RouteShipDrive own = drive(TestDrives.TS_2, false);
    RouteShipDrive flown = isChosen ? CHOSEN : own;
    RouteShipValues guessed = new RouteShipValues(74, List.of(1, 8), true, own);

    RouteContent known = plan(ship(guessed).entry(null, 0, item), flown, ship(own)).content();
    assertThat(known.getShips().getFirst().values()).isEqualTo(hold(flown));
    assertThat(known.getRequest().ships().getFirst().values().scuEstimated()).isFalse();

    RouteContent estimated = plan(ship(own).entry(null, 0, item), flown, ship(guessed)).content();
    assertThat(estimated.getShips().getFirst().values()).isEqualTo(guessed.withDrive(flown));
    assertThat(estimated.getRequest().ships().getFirst().values().scuEstimated()).isTrue();
  }

  @Test
  void aShipThatFliesOrHoldsOtherwiseIsRefusedAndNeverRelabelled() {
    RouteShipEntry entry = computedFor.entry(null, 0, null);
    RouteShipDrive alike = drive(TestDrives.TS_2, true);

    assertThat(plan(entry, alike, ship(alike)).fleet()).hasSize(1);
    for (RouteShipValues other :
        List.of(
            hold(drive(TestDrives.BEACON, true)),
            hold(RouteShipDrive.of(TestDrives.known(TestDrives.TS_2))),
            hold(null),
            new RouteShipValues(75, List.of(1, 8), false, alike),
            new RouteShipValues(74, List.of(1), false, alike))) {
      assertThatThrownBy(() -> plan(entry, alike, ship(other)))
          .isInstanceOf(TradeRouteProblemException.class)
          .hasMessage("error.traderoute.fleet.changed");
    }
    assertThatThrownBy(() ->
            FleetPlan.of(
                found(entry, CHOSEN), List.of(UNIT, UNIT), new FleetBoard(List.of(computedFor))))
        .isInstanceOf(TradeRouteProblemException.class);
  }

  @Test
  void aShipTypeKeepsTheDriveItWasComputedWith() {
    FleetShip type = new FleetShip(computedFor.unit(), "Hauler", null, null, null, 74, null);
    RouteShipEntry entry = type.entry(null, 0, null);

    FleetPlan plan = plan(entry, CHOSEN, type);

    assertThat(plan.content().getRequest().ships()).containsExactly(entry);
    assertThat(plan.content().getShips()).containsExactly(planned(CHOSEN));
  }

  @Test
  void aPlanForNoUnitKeepsNoStartingCapital() {
    RouteShipEntry entry = computedFor.entry(5L, 3, null);

    FleetPlan plan =
        FleetPlan.of(found(entry, CHOSEN), List.of(), new FleetBoard(List.of(computedFor)));

    assertThat(plan.fleet()).isEmpty();
    assertThat(plan.content().getRequest().ships())
        .containsExactly(entry.withStartingCapital(null));
  }

  private static FleetPlan plan(RouteShipEntry entry, RouteShipDrive flown, FleetShip today) {
    return FleetPlan.of(found(entry, flown), List.of(UNIT), new FleetBoard(List.of(today)));
  }

  private static JobRoute found(RouteShipEntry entry, RouteShipDrive flown) {
    return new JobRoute(
        RouteJobKind.REPLAN,
        true,
        RouteWorld.request(3, false).withShips(List.of(entry)),
        List.of(planned(flown)),
        new RandomRoutes().route(),
        "before",
        MemberHoldings.NONE);
  }

  private static RouteJobShip planned(RouteShipDrive drive) {
    return new RouteJobShip(SHIP_TYPE, null, 72, hold(drive), null);
  }

  private static RouteShipDrive drive(QuantumDrive values, boolean isStale) {
    return new RouteShipDrive(
        ITEM,
        DriveSource.LOADOUT,
        isStale,
        isStale ? Set.of(DriveEstimate.STALE_LOADOUT_ENTRY) : Set.of(),
        values,
        null);
  }

  private static RouteShipValues hold(RouteShipDrive drive) {
    return new RouteShipValues(74, List.of(1, 8), false, drive);
  }

  private static FleetShip ship(RouteShipDrive drive) {
    return ship(hold(drive));
  }

  private static FleetShip ship(RouteShipValues values) {
    UUID hangarShip = UUID.randomUUID();
    return new FleetShip(
        new RouteUnit(UNIT, "Alpha", SHIP_TYPE, hangarShip, null, false),
        "Hauler",
        null,
        hangarShip,
        values,
        values.scu(),
        null);
  }
}
