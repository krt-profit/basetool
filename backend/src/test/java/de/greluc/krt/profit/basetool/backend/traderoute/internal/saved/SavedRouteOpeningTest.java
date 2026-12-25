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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.saved;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipEntry;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.OtherShips;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.ReopenedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A refused job leaves the saved route unopened (REQ-TXCH-014). */
class SavedRouteOpeningTest {

  private static final JobOwner OWNER = new JobOwner(new UUID(1, 1), RouteJobChannel.WEB);
  private static final UUID ROUTE = new UUID(2, 1);
  private static final IllegalStateException REFUSAL = new IllegalStateException("refused");
  private static final Consumer<RouteJob> REFUSING =
      _ -> {
        throw REFUSAL;
      };

  private final SavedRouteService routes = mock(SavedRouteService.class);
  private final RouteReopening reopening = mock(RouteReopening.class);
  private final OtherShips otherShips = mock(OtherShips.class);
  private final SavedRouteOpening opening = new SavedRouteOpening(routes, reopening, otherShips);

  @BeforeEach
  void reopenTheRoute() {
    RouteContent content = mock(RouteContent.class);
    when(routes.read(OWNER.memberId(), ROUTE)).thenReturn(new StoredRoute(ROUTE, 1, content));
    when(otherShips.on(any(), any(), any())).thenReturn(content);
    when(reopening.reopen(any(), any(), any()))
        .thenReturn(new ReopenedRoute(mock(RouteJob.class), ReopenedRoute.State.COMPUTABLE));
  }

  @Test
  void aRefusedJobOnTheOwnShipsIsNoOpening() {
    assertThatThrownBy(() -> opening.open(OWNER, ROUTE, REFUSING)).isSameAs(REFUSAL);

    verify(routes, never()).markOpened(any(), any(), any());
  }

  @Test
  void aRefusedJobOnOtherShipsIsNoOpening() {
    List<RouteShipEntry> ships = List.of(mock(RouteShipEntry.class));

    assertThatThrownBy(() -> opening.openWith(OWNER, ROUTE, ships, REFUSING)).isSameAs(REFUSAL);

    verify(routes, never()).markOpened(any(), any(), any());
  }
}
