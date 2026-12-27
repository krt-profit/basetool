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
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipValues;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What a flight stores of its route (REQ-TRADE-104). */
class FlightTest {

  private static final RouteShipDrive ASSUMED =
      new RouteShipDrive(
          null,
          DriveSource.FACTORY,
          false,
          Set.of(DriveEstimate.FACTORY_DRIVE_ASSUMED),
          TestDrives.TS_2,
          null);

  @Test
  void theStartedAndTheReplannedRouteAreEstimatesOnlyForAReasonTheShipsTell() {
    Flight told = flying(ASSUMED);
    Flight concealed = flying(null);
    assertThat(told.getPlan().getRoute().estimated()).isTrue();
    assertThat(concealed.getPlan().getRoute().estimated()).isFalse();

    told.setPlan(replanned());
    concealed.setPlan(replanned());

    assertThat(told.getPlan().getRoute().estimated()).isTrue();
    assertThat(concealed.getPlan().getRoute().estimated()).isFalse();
  }

  private static Flight flying(RouteShipDrive drive) {
    RouteShipValues values = new RouteShipValues(96, List.of(), false, drive);
    return Flight.of(
        JobsForSaving.REQUEST,
        List.of(new RouteJobShip(new UUID(1, 1), null, 96, values, null)),
        new RandomRoutes().routeWithoutReasons(),
        JobsForSaving.DATA_VERSION,
        Instant.EPOCH);
  }

  private static FlightPlan replanned() {
    return new FlightPlan(
        JobsForSaving.REQUEST,
        new RandomRoutes().routeWithoutReasons(),
        JobsForSaving.DATA_VERSION,
        1);
  }
}
