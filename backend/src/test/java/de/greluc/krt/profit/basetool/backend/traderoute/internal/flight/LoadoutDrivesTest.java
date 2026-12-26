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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What a reader outside the mission's circle does not see of a flight (REQ-TRADE-104). */
class LoadoutDrivesTest {

  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final RouteShipValues VALUES =
      new RouteShipValues(
          64, List.of(1), false, RouteShipDrive.of(TestDrives.known(TestDrives.TS_2)));

  /** A ship on its loadout's drive, a forgotten one on a chosen drive, and a ship type. */
  private static final List<FlownUnit> FLEET =
      List.of(
          new FlownUnit(UUID.randomUUID(), UUID.randomUUID(), true, true),
          new FlownUnit(UUID.randomUUID(), null, true, false),
          new FlownUnit(UUID.randomUUID(), null, false, false));

  @Test
  void everyShipThatBringsADriveIsConcealed() {
    assertThat(LoadoutDrives.positionsIn(FLEET)).containsExactlyInAnyOrder(0, 1);
  }

  @Test
  void onlyTheDriveOfALoadoutIsLeftOutOfTheShips() {
    RouteJobShip ship = new RouteJobShip(SHIP_TYPE, null, 64, VALUES, null);

    assertThat(LoadoutDrives.without(List.of(ship, ship, ship), FLEET))
        .containsExactly(ship.withoutDrive(), ship, ship);
  }

  @Test
  void theRequestLosesTheDriveOfALoadoutAlsoBesideAChosenOne() {
    RouteShipEntry entry = new RouteShipEntry(SHIP_TYPE, null, null, null, 0, null, null, VALUES);
    RouteRequest request = JobsForSaving.REQUEST.withShips(List.of(entry, entry, entry));

    assertThat(LoadoutDrives.without(request, FLEET).ships())
        .containsExactly(entry.withoutOwnDrive(), entry.withoutOwnDrive(), entry);
  }

  @Test
  void aMembersOwnFlightLosesNothing() {
    RouteJobShip ship = new RouteJobShip(SHIP_TYPE, null, 64, VALUES, null);

    assertThat(LoadoutDrives.without(List.of(ship), List.of())).containsExactly(ship);
  }
}
