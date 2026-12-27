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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDriveQuery;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrives;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A copy for a member outside the circle names no drive of a loadout (REQ-TRADE-105). */
class TypeDrivesTest {

  private static final UUID TYPE = new UUID(1, 1);
  private static final RouteShipDrive LOADOUT =
      new RouteShipDrive(
          new UUID(1, 2),
          DriveSource.LOADOUT,
          false,
          Set.of(DriveEstimate.STALE_LOADOUT_ENTRY),
          TestDrives.BEACON,
          null);
  private static final RouteShipEntry SHIP =
      new RouteShipEntry(
          TYPE,
          null,
          null,
          null,
          0,
          null,
          null,
          new RouteShipValues(64, List.of(), false, LOADOUT));

  private final ShipDrives drives = mock(ShipDrives.class);
  private final TypeDrives typeDrives = new TypeDrives(drives);

  @Test
  void onlyAConcealedShipFliesTheDriveOfItsType() {
    ShipDriveQuery ofType = new ShipDriveQuery(TYPE, null, null);
    when(drives.effectiveOf(List.of(ofType, ofType)))
        .thenReturn(
            List.of(TestDrives.known(TestDrives.TS_2), TestDrives.known(TestDrives.HURACAN)));

    List<RouteShipEntry> copied = typeDrives.insteadOf(List.of(SHIP, SHIP), Set.of(1));

    assertThat(copied.getFirst()).isEqualTo(SHIP);
    assertThat(copied.getLast().values())
        .isEqualTo(
            new RouteShipValues(
                64, List.of(), false, RouteShipDrive.of(TestDrives.known(TestDrives.HURACAN))));
  }

  @Test
  void withNothingToConcealEveryShipStaysAsItIs() {
    when(drives.effectiveOf(any())).thenThrow(new AssertionError("no drive is asked for"));

    assertThat(typeDrives.insteadOf(List.of(SHIP), Set.of())).containsExactly(SHIP);
  }
}
