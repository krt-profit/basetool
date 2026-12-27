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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobShip;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipLoadout;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** How a stored route is copied for others (REQ-TRADE-087). */
class RouteContentTest {

  private static final UUID HANGAR_SHIP = UUID.randomUUID();
  private static final UUID LOADOUT = UUID.randomUUID();
  private static final UUID CATERPILLAR = UUID.randomUUID();
  private static final UUID RETALIATOR = UUID.randomUUID();

  @Test
  void aCopyHoldsOnlyTypesWithTheValuesTheSnapshotCountsWith() {
    RouteShipValues crafted =
        new RouteShipValues(
            72,
            List.of(1, 8),
            false,
            new RouteShipDrive(
                UUID.randomUUID(),
                DriveSource.LOADOUT,
                true,
                Set.of(),
                TestDrives.BEACON,
                "4.10.0"));
    RouteShipValues factory = new RouteShipValues(576, List.of(32), false, null);
    RouteRequest request =
        RouteWorld.request(3, true)
            .withShips(
                List.of(
                    new RouteShipEntry(CATERPILLAR, 2, null, null, 0, null, null, null),
                    new RouteShipEntry(
                        null,
                        null,
                        HANGAR_SHIP,
                        UUID.randomUUID(),
                        8,
                        5_000L,
                        new RouteShipLoadout(RouteLoadoutKind.STORED, LOADOUT),
                        null)));
    RouteContent own =
        new RouteContent(
            request,
            List.of(
                new RouteJobShip(CATERPILLAR, null, 576, factory, null),
                new RouteJobShip(CATERPILLAR, null, 576, factory, null),
                new RouteJobShip(
                    RETALIATOR,
                    HANGAR_SHIP,
                    64,
                    crafted,
                    new RouteJobLoadout(LOADOUT, false, List.of()))),
            new RandomRoutes().route(),
            "v1");

    RouteContent copy = own.withoutMemberShips();

    assertThat(copy.getRequest().ships())
        .containsExactly(
            new RouteShipEntry(CATERPILLAR, 2, null, null, 0, null, null, factory),
            new RouteShipEntry(RETALIATOR, null, null, null, 8, null, null, crafted));
    assertThat(copy.getShips())
        .containsExactly(
            new RouteJobShip(CATERPILLAR, null, 576, factory, null),
            new RouteJobShip(CATERPILLAR, null, 576, factory, null),
            new RouteJobShip(RETALIATOR, null, 64, crafted, null));
    assertThat(copy.getRoute()).isEqualTo(own.getRoute());
    assertThat(own.getShips().getLast().hangarShipId()).isEqualTo(HANGAR_SHIP);
  }
}
