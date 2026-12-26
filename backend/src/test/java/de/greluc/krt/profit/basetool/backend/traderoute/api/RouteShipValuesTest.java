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

import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** When a ship counts as changed since a flight froze it (REQ-TRADE-133). */
class RouteShipValuesTest {

  private static final UUID ITEM = new UUID(1, 2);
  private static final RouteShipDrive DRIVE =
      new RouteShipDrive(ITEM, DriveSource.LOADOUT, false, Set.of(), TestDrives.BEACON, "4.10.0");
  private static final RouteShipValues FROZEN = values(64, List.of(1, 8), false, DRIVE);

  @Test
  void whatTheValuesRestOnIsNoChange() {
    RouteShipDrive toldOtherwise =
        new RouteShipDrive(
            ITEM,
            DriveSource.FACTORY,
            true,
            Set.of(DriveEstimate.STALE_LOADOUT_ENTRY),
            TestDrives.BEACON,
            "4.11.0");

    assertThat(values(64, List.of(1, 8), true, toldOtherwise).performsLike(FROZEN)).isTrue();
    assertThat(
            values(64, List.of(1, 8), true, null)
                .performsLike(values(64, List.of(1, 8), false, null)))
        .isTrue();
  }

  @Test
  void anotherHoldAnotherBoxOrAnotherDriveIsAChange() {
    assertThat(
            List.of(
                values(60, List.of(1, 8), false, DRIVE),
                values(64, List.of(1), false, DRIVE),
                values(64, List.of(1, 8), false, null),
                values(64, List.of(1, 8), false, drive(new UUID(1, 3), TestDrives.BEACON)),
                values(64, List.of(1, 8), false, drive(ITEM, TestDrives.TS_2))))
        .allSatisfy(now -> {
          assertThat(now.performsLike(FROZEN)).isFalse();
          assertThat(FROZEN.performsLike(now)).isFalse();
        });
  }

  private static RouteShipDrive drive(UUID item, QuantumDrive values) {
    return new RouteShipDrive(item, DriveSource.LOADOUT, false, Set.of(), values, "4.10.0");
  }

  private static RouteShipValues values(
      int scu, List<Integer> sizes, boolean estimated, RouteShipDrive drive) {
    return new RouteShipValues(scu, sizes, estimated, drive);
  }
}
