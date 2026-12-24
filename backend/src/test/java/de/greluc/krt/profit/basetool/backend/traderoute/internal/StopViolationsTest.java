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

import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.StopViolation;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQueries;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteRatings;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** What the stops of a route break of its request (REQ-TRADE-062). */
class StopViolationsTest {

  private static final UUID MINE = new UUID(0, 1);
  private static final UUID CITY = new UUID(0, 2);

  @Test
  void everyStopNamesAllItBreaks() {
    TravelGeometry geometry = mock(TravelGeometry.class);
    when(geometry.avoidedTerminals(any())).thenReturn(Set.of(MINE));
    RouteData data = mock(RouteData.class);
    when(data.geometry()).thenReturn(geometry);
    ResolvedRequest request =
        new ResolvedRequest(
            new RouteRequestResolverTest.Draft()
                .systems(Set.of(new UUID(5, 1)))
                .excluded(Set.of(CITY))
                .start(CITY)
                .build(),
            RouteQueries.with(RouteObjective.MAX_PROFIT),
            Set.of(),
            data,
            new RouteSnapshot(
                Set.of(),
                Map.of(MINE, terminal(MINE, null), CITY, terminal(CITY, new UUID(5, 1))),
                Set.of(),
                Map.of(),
                RouteQueries.LOADING,
                List.of(),
                RouteRatings.NONE),
            TravelConditions.WITHOUT_SHIP,
            List.of(),
            0);

    assertThat(new StopViolations(request).of(List.of(MINE, CITY)))
        .containsExactly(
            Set.of(StopViolation.STAR_SYSTEM, StopViolation.AVOIDED, StopViolation.START),
            Set.of(StopViolation.EXCLUDED));
  }

  private static RouteTerminal terminal(UUID id, @Nullable UUID system) {
    return new RouteTerminal(
        id,
        system,
        null,
        LocationKind.CITY,
        Set.of(LoadingMode.LOADING_DOCK),
        32,
        false,
        null,
        null);
  }
}
