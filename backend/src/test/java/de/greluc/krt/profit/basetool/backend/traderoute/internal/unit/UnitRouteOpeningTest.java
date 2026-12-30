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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnitRepository;
import de.greluc.krt.profit.basetool.backend.orgunit.api.Squadron;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RandomRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TradeRouteLiveSync;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.ReopenedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteEcho;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.RouteReopening;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.SourceRoutes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.edit.StoredRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.job.JobOwner;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.JobsForSaving;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.saved.SavedRouteService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionTemplate;

/** Opening a unit route reads one state of it and writes nothing (REQ-TRADE-096). */
class UnitRouteOpeningTest {

  private static final UUID ROUTE = UUID.randomUUID();
  private static final JobOwner READER = new JobOwner(UUID.randomUUID(), RouteJobChannel.WEB);
  private static final RouteContent CONTENT =
      new RouteContent(
          JobsForSaving.REQUEST, JobsForSaving.SHIPS, new RandomRoutes().route(), "data");

  private final UnitRouteRepository routes = mock(UnitRouteRepository.class);
  private final UnitRouteAccess access = mock(UnitRouteAccess.class);
  private final RouteReopening reopening = mock(RouteReopening.class);
  private final Squadron unit = new Squadron();
  private long storedVersion;
  private UnitRouteOpening opening;

  @BeforeEach
  void setUp() {
    unit.setId(UUID.randomUUID());
    when(access.canRead(unit.getId())).thenReturn(true);
    when(access.canRead(any(UnitRoute.class))).thenCallRealMethod();
    when(access.rightsOf(READER.memberId())).thenReturn(mock(UnitRouteAccess.Rights.class));
    when(routes.findLine(ROUTE)).thenAnswer(_ -> Optional.of(line()));
    when(routes.findById(ROUTE)).thenAnswer(_ -> Optional.of(stored()));
    when(reopening.reopen(any(), eq(READER), eq(RouteEcho.FULL)))
        .thenReturn(new ReopenedRoute(mock(RouteJob.class), ReopenedRoute.State.COMPUTABLE));
    opening =
        new UnitRouteOpening(
            new UnitRouteService(
                routes,
                access,
                mock(OrgUnitRepository.class),
                mock(SavedRouteService.class),
                mock(SourceRoutes.class),
                mock(AuditRecorder.class),
                mock(TradeRouteLiveSync.class),
                mock(TransactionTemplate.class),
                Clock.systemUTC()),
            reopening);
  }

  @Test
  void aChangeBetweenTheTwoReadsNeverGivesTheOldContentTheNewCounter() {
    when(routes.findLine(ROUTE))
        .thenAnswer(_ -> {
          UnitRouteLine line = line();
          storedVersion++;
          return Optional.of(line);
        });

    UnitRouteOpened opened = opening.open(READER, ROUTE);

    assertThat(opened.route().contentVersion()).isLessThanOrEqualTo(recomputed().contentVersion());
  }

  @Test
  void theRecomputedRouteIsStoredNowhere() {
    opening.open(READER, ROUTE);

    verify(reopening).reopen(any(), eq(READER), eq(RouteEcho.FULL));
    verifyNoMoreInteractions(reopening);
    verify(routes).findLine(ROUTE);
    verify(routes).findById(ROUTE);
    verifyNoMoreInteractions(routes);
  }

  private StoredRoute recomputed() {
    ArgumentCaptor<StoredRoute> asked = ArgumentCaptor.captor();
    verify(reopening).reopen(asked.capture(), eq(READER), eq(RouteEcho.FULL));
    return asked.getValue();
  }

  private UnitRouteLine line() {
    return new UnitRouteLine(
        ROUTE,
        unit,
        null,
        null,
        "Ore",
        null,
        "a, b",
        1,
        1,
        BigDecimal.ONE,
        null,
        null,
        BigDecimal.ONE,
        null,
        0,
        storedVersion,
        Instant.EPOCH);
  }

  private UnitRoute stored() {
    UnitRoute route = new UnitRoute();
    route.setId(ROUTE);
    route.setOwningOrgUnit(unit);
    route.setName("Ore");
    route.setContent(CONTENT);
    route.setContentVersion(storedVersion);
    return route;
  }
}
