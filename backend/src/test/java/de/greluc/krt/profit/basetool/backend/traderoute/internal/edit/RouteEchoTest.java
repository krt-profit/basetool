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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.LoadoutSlotKind;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInPart;
import de.greluc.krt.profit.basetool.backend.loadout.api.StandInReason;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ConcealedDrives;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * What a reader who may not see a loadout learns about its ship, which travels as its type with
 * explicit values beside what its loadout means (REQ-TRADE-104).
 */
class RouteEchoTest {

  private static final UUID SHIP_TYPE = UUID.randomUUID();
  private static final UUID CHOSEN_DRIVE = UUID.randomUUID();
  private static final RouteEcho CONCEALING =
      new RouteEcho(RouteJobKind.CHECK, new ConcealedDrives(Set.of(0)));

  private static final RouteJobShip SHIP =
      new RouteJobShip(
          SHIP_TYPE,
          null,
          90,
          new RouteShipValues(
              100, List.of(8), false, RouteShipDrive.of(TestDrives.known(TestDrives.TS_2))),
          new RouteJobLoadout(
              UUID.randomUUID(),
              true,
              List.of(new StandInPart("bay", LoadoutSlotKind.MODULE, StandInReason.PART_RETIRED))));

  @Test
  void aReaderOfTheLoadoutGetsTheShipAsItIs() {
    assertThat(RouteEcho.FULL.shipsOf(request(null), List.of(SHIP))).containsExactly(SHIP);
  }

  @Test
  void aConcealedLoadoutKeepsOnlyWhatTheRoutePlansWith() {
    assertThat(CONCEALING.shipsOf(request(null), List.of(SHIP)))
        .singleElement()
        .satisfies(ship -> {
          assertThat(ship.plannedScu()).isEqualTo(90);
          assertThat(ship.values().scu()).isEqualTo(100);
          assertThat(ship.values().drive()).isNull();
          assertConcealed(ship);
        });
  }

  @Test
  void aDriveChosenForTheRouteStaysWhileTheLoadoutIsConcealed() {
    assertThat(CONCEALING.shipsOf(request(CHOSEN_DRIVE), List.of(SHIP)))
        .singleElement()
        .satisfies(ship -> {
          assertThat(ship.values()).isEqualTo(SHIP.values());
          assertConcealed(ship);
        });
  }

  private static void assertConcealed(RouteJobShip ship) {
    assertThat(ship.loadout()).isEqualTo(new RouteJobLoadout(null, false, List.of()));
  }

  private static RouteRequest request(@Nullable UUID quantumDriveId) {
    return RouteRequest.fresh(
        List.of(
            new RouteShipEntry(
                SHIP_TYPE, null, null, quantumDriveId, 10, null, null, SHIP.values())));
  }
}
