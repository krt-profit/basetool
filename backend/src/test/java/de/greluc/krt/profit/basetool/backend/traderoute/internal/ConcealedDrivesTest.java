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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** What a reader outside the mission's circle does not see of its ships (REQ-TRADE-104). */
class ConcealedDrivesTest {

  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final RouteShipDrive OF_TYPE =
      RouteShipDrive.of(TestDrives.known(TestDrives.TS_2));

  @Test
  void aUnitThatBringsALoadoutIsConcealedAlsoOnAChosenDrive() {
    List<RouteShipEntry> ships =
        List.of(entry(1, null, OF_TYPE), entry(1, UUID.randomUUID(), OF_TYPE), typed());

    ConcealedDrives found = ConcealedDrives.in(ships, List.of(true, true, false));

    assertThat(found.entries()).containsExactlyInAnyOrder(0, 1);
    assertThat(found.flownIn(JobsForSaving.REQUEST.withShips(ships))).containsExactly(0);
  }

  @ParameterizedTest
  @MethodSource("drivesOfLoadouts")
  void withoutAFleetTheValuesTellWhichDriveIsOfALoadout(@NotNull RouteShipDrive drive) {
    List<RouteShipEntry> ships =
        List.of(typed(), entry(2, null, drive), entry(1, null, null), withoutValues());

    assertThat(ConcealedDrives.in(ships, List.of()).entries()).containsExactly(1);
  }

  static Stream<RouteShipDrive> drivesOfLoadouts() {
    return Stream.of(
        drive(DriveSource.LOADOUT, Set.of()),
        drive(DriveSource.LOADOUT, Set.of(DriveEstimate.SUBSTITUTE_VALUES)),
        drive(DriveSource.FACTORY, Set.of(DriveEstimate.STALE_LOADOUT_ENTRY)),
        drive(DriveSource.FACTORY, Set.of(DriveEstimate.EMPTY_LOADOUT_SLOT)));
  }

  @Test
  void theDriveOfATypeAndAChosenOneAreNotOfALoadout() {
    assertThat(OF_TYPE.isOfLoadout()).isFalse();
    assertThat(drive(DriveSource.FACTORY, Set.of(DriveEstimate.SUBSTITUTE_VALUES)).isOfLoadout())
        .isFalse();
    assertThat(drive(DriveSource.CHOSEN, Set.of()).isOfLoadout()).isFalse();
  }

  @Test
  void everyShipOfAConcealedEntryLosesItsDriveAndNoOther() {
    RouteRequest request =
        JobsForSaving.REQUEST.withShips(
            List.of(typed(), entry(2, null, OF_TYPE), entry(1, UUID.randomUUID(), OF_TYPE)));
    RouteJobShip ship = new RouteJobShip(SHIP_TYPE, null, 64, values(OF_TYPE), null);

    assertThat(new ConcealedDrives(Set.of(1, 2)).without(request, Collections.nCopies(4, ship)))
        .containsExactly(ship, ship.withoutDrive(), ship.withoutDrive(), ship);
  }

  @Test
  void theRequestLosesTheDriveOfALoadoutAlsoBesideAChosenOne() {
    RouteShipEntry chosen = entry(1, UUID.randomUUID(), OF_TYPE);
    RouteRequest request = JobsForSaving.REQUEST.withShips(List.of(typed(), chosen));

    assertThat(new ConcealedDrives(Set.of(1)).without(request).ships())
        .containsExactly(typed(), chosen.withoutOwnDrive());
  }

  @Test
  void whereNothingIsConcealedNothingIsLeftOut() {
    RouteRequest request = JobsForSaving.REQUEST.withShips(List.of(typed()));
    RouteJobShip ship = new RouteJobShip(SHIP_TYPE, null, 64, values(OF_TYPE), null);

    assertThat(ConcealedDrives.NONE.without(request)).isEqualTo(request);
    assertThat(ConcealedDrives.NONE.without(request, List.of(ship))).containsExactly(ship);
  }

  private static @NotNull RouteShipEntry typed() {
    return entry(1, null, OF_TYPE);
  }

  private static @NotNull RouteShipEntry withoutValues() {
    return new RouteShipEntry(SHIP_TYPE, null, null, null, 0, null, null, null);
  }

  private static @NotNull RouteShipEntry entry(
      int count, @Nullable UUID chosen, @Nullable RouteShipDrive drive) {
    return new RouteShipEntry(SHIP_TYPE, count, null, chosen, 0, null, null, values(drive));
  }

  private static @NotNull RouteShipValues values(@Nullable RouteShipDrive drive) {
    return new RouteShipValues(64, List.of(1), false, drive);
  }

  private static @NotNull RouteShipDrive drive(
      @NotNull DriveSource source, @NotNull Set<DriveEstimate> estimates) {
    return new RouteShipDrive(
        OF_TYPE.itemId(), source, false, estimates, OF_TYPE.values(), OF_TYPE.gameVersion());
  }
}
