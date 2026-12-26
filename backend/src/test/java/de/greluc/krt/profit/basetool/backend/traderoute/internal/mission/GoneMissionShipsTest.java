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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.hangar.api.ExistingShips;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FleetFlights;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownFleet;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flight.FlownUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Which mission routes forget a ship, and what a broken one holds up (REQ-TRADE-154). */
class GoneMissionShipsTest {

  private static final UUID BROKEN = new UUID(1, 1);
  private static final UUID PLANNED = new UUID(1, 2);
  private static final UUID FLOWN = new UUID(1, 3);
  private static final UUID UNTOUCHED = new UUID(1, 4);
  private static final UUID GONE = new UUID(2, 1);
  private static final UUID PRESENT = new UUID(2, 2);

  private final MissionRouteRepository routes = mock(MissionRouteRepository.class);
  private final FleetFlights flights = mock(FleetFlights.class);
  private final ExistingShips hangar = mock(ExistingShips.class);
  private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
  private final GoneMissionShips ships =
      new GoneMissionShips(routes, flights, hangar, new TransactionTemplate(transactions));
  private final List<RuntimeException> failures = new ArrayList<>();

  @Test
  void aBrokenRouteHoldsUpNoOther_andTheHangarIsAskedOnce() {
    IllegalStateException broken = new IllegalStateException("cannot be written");
    when(routes.findFleets())
        .thenReturn(
            List.of(
                new StoredFleet(BROKEN, List.of(member(GONE))),
                new StoredFleet(PLANNED, List.of(member(GONE), member(PRESENT))),
                new StoredFleet(UNTOUCHED, List.of(member(PRESENT)))));
    when(flights.fleets())
        .thenReturn(
            List.of(
                new FlownFleet(
                    FLOWN, List.of(new FlownUnit(UUID.randomUUID(), GONE, true, true)))));
    when(hangar.findExistingIds(anyCollection())).thenReturn(Set.of(PRESENT));
    when(routes.lock(BROKEN)).thenThrow(broken);
    when(flights.forgetShips(any(), any())).thenReturn(true);

    assertThat(ships.forget(failures::add)).isEqualTo(2);

    assertThat(failures).containsExactly(broken);
    verify(hangar).findExistingIds(Set.of(GONE, PRESENT));
    verify(flights).forgetShips(PLANNED, Set.of(GONE));
    verify(flights).forgetShips(FLOWN, Set.of(GONE));
    verify(routes, never()).lock(UNTOUCHED);
    verify(transactions).rollback(any());
  }

  @Test
  void withoutANamedShipTheHangarIsNotAsked() {
    when(routes.findFleets()).thenReturn(List.of(new StoredFleet(PLANNED, List.of(member(null)))));

    assertThat(ships.forget(failures::add)).isZero();

    verify(hangar, never()).findExistingIds(anyCollection());
  }

  private static FleetMember member(UUID ship) {
    return new FleetMember(UUID.randomUUID(), "Alpha", ship, ship != null, null, 0, null);
  }
}
