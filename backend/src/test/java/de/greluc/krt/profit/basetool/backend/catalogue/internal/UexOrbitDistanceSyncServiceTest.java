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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexOrbitDistanceDto;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs {@link UexOrbitDistanceSyncService} against the Flyway-built schema with a stubbed client:
 * every ordered pair of live systems is asked for, the distances follow a complete run, and a
 * failed one leaves them as they were (REQ-TRADE-010).
 */
@SpringBootTest
@Transactional
class UexOrbitDistanceSyncServiceTest {

  /** UEX ids far above anything the seed data carries. */
  private static final int TEST_UEX_ID = 992_000;

  private static final int ALPHA = TEST_UEX_ID + 1;
  private static final int BETA = TEST_UEX_ID + 2;
  private static final int CLOSED = TEST_UEX_ID + 3;
  private static final int UNKNOWN_ORBIT = TEST_UEX_ID + 99;

  @Autowired private OrbitDistanceRepository distanceRepository;
  @Autowired private OrbitRepository orbitRepository;
  @Autowired private StarSystemRepository starSystemRepository;

  private final UexClient uexClient = mock(UexClient.class);
  private final SyncRunProgress progress = new SyncRunProgress();
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

  private UexOrbitDistanceSyncService service;
  private SyncRunProgress.Snapshot run;
  private StarSystem alpha;
  private StarSystem beta;
  private Orbit alphaOrbit;
  private Orbit alphaMoonOrbit;
  private Orbit betaOrbit;

  @BeforeEach
  void setUp() {
    alpha = starSystem(ALPHA, "Distance-Test-Alpha", true);
    beta = starSystem(BETA, "Distance-Test-Beta", true);
    starSystem(CLOSED, "Distance-Test-Closed", false);
    alphaOrbit = orbit(TEST_UEX_ID + 1, "Distance-Test-Alpha-1");
    alphaMoonOrbit = orbit(TEST_UEX_ID + 2, "Distance-Test-Alpha-2");
    betaOrbit = orbit(TEST_UEX_ID + 3, "Distance-Test-Beta-1");
    starSystemRepository.flush();
    orbitRepository.flush();
    service =
        new UexOrbitDistanceSyncService(
            uexClient,
            distanceRepository,
            orbitRepository,
            starSystemRepository,
            new SyncChunkWriter(new RecordingTransactionManager(), progress),
            events);
    run = progress.begin(UUID.randomUUID());
    when(uexClient.getOrbitDistances(anyInt(), anyInt()))
        .thenReturn(UexClient.FetchResult.of(List.of()));
    answer(ALPHA, ALPHA, row(1, alphaOrbit, alphaMoonOrbit, 12));
    answer(ALPHA, BETA, row(2, alphaOrbit, betaOrbit, 77));
    answer(BETA, ALPHA, row(3, betaOrbit, alphaOrbit, 78));
  }

  @AfterEach
  void endRun() {
    progress.end();
  }

  @Test
  @DisplayName("every ordered pair of live systems is asked for, a closed system never")
  void asksForEveryOrderedPairOfLiveSystems() {
    assertThat(service.syncOrbitDistances()).isEqualTo(3);

    verify(uexClient).getOrbitDistances(ALPHA, ALPHA);
    verify(uexClient).getOrbitDistances(ALPHA, BETA);
    verify(uexClient).getOrbitDistances(BETA, ALPHA);
    verify(uexClient).getOrbitDistances(BETA, BETA);
    verify(uexClient, never()).getOrbitDistances(ALPHA, CLOSED);
    verify(uexClient, never()).getOrbitDistances(CLOSED, ALPHA);
  }

  @Test
  @DisplayName("a distance is stored per direction in whole Gm")
  void storesTheDistancePerDirection() {
    service.syncOrbitDistances();

    assertThat(distancesGm(alpha, beta)).containsExactly(77);
    assertThat(distancesGm(beta, alpha)).containsExactly(78);
    assertThat(distancesGm(alpha, alpha)).containsExactly(12);
    assertThat(run.getApplied()).isEqualTo(3);
    verify(events).publishEvent(new TravelDataChangedEvent());
  }

  @Test
  @DisplayName("a second run changes, adds and removes what UEX changed")
  void followsTheListOfALaterRun() {
    service.syncOrbitDistances();
    answer(ALPHA, ALPHA, row(4, alphaMoonOrbit, alphaOrbit, 13));
    answer(ALPHA, BETA, row(2, alphaOrbit, betaOrbit, 80));

    assertThat(service.syncOrbitDistances()).isEqualTo(3);

    assertThat(distancesGm(alpha, beta)).containsExactly(80);
    assertThat(distancesGm(alpha, alpha)).containsExactly(13);
  }

  @Test
  @DisplayName("a row with an unknown orbit or without a distance is skipped and counted")
  void skipsAndCountsUnusableRows() {
    answer(
        ALPHA,
        BETA,
        row(2, alphaOrbit, betaOrbit, 77),
        new UexOrbitDistanceDto(5, UNKNOWN_ORBIT, betaOrbit.getIdOrbit(), 9),
        row(6, alphaMoonOrbit, betaOrbit, null));

    assertThat(service.syncOrbitDistances()).isEqualTo(3);

    assertThat(distancesGm(alpha, beta)).containsExactly(77);
    assertThat(run.getSkipped()).isEqualTo(2);
  }

  @Test
  @DisplayName("a pair UEX answers empty keeps its stored distances")
  void anEmptyPairKeepsItsDistances() {
    service.syncOrbitDistances();
    answer(ALPHA, BETA);

    assertThat(service.syncOrbitDistances()).isEqualTo(2);

    assertThat(distancesGm(alpha, beta)).containsExactly(77);
  }

  @Test
  @DisplayName("one pair that could not be read fails the run and changes nothing")
  void aFailedPairKeepsEveryDistance() {
    service.syncOrbitDistances();
    answer(ALPHA, ALPHA, row(1, alphaOrbit, alphaMoonOrbit, 99));
    when(uexClient.getOrbitDistances(BETA, BETA))
        .thenReturn(UexClient.FetchResult.partial(List.of()));

    assertThatThrownBy(service::syncOrbitDistances).isInstanceOf(IllegalStateException.class);

    verify(events, times(1)).publishEvent(new TravelDataChangedEvent());
    assertThat(distancesGm(alpha, alpha)).containsExactly(12);
  }

  @Test
  @DisplayName("a run without one distance between known orbits fails and changes nothing")
  void aRunWithoutADistanceFails() {
    service.syncOrbitDistances();
    answer(ALPHA, ALPHA);
    answer(ALPHA, BETA);
    answer(BETA, ALPHA);

    assertThatThrownBy(service::syncOrbitDistances).isInstanceOf(IllegalStateException.class);

    assertThat(distancesGm(alpha, beta)).containsExactly(77);
  }

  private void answer(int originSystem, int destinationSystem, UexOrbitDistanceDto... rows) {
    when(uexClient.getOrbitDistances(originSystem, destinationSystem))
        .thenReturn(UexClient.FetchResult.of(List.of(rows)));
  }

  private static UexOrbitDistanceDto row(
      int id, Orbit origin, Orbit destination, Integer distance) {
    return new UexOrbitDistanceDto(id, origin.getIdOrbit(), destination.getIdOrbit(), distance);
  }

  private List<Integer> distancesGm(StarSystem origin, StarSystem destination) {
    return distanceRepository.findAll().stream()
        .filter(distance ->
            distance.getOriginStarSystem().getId().equals(origin.getId())
                && distance.getDestinationStarSystem().getId().equals(destination.getId()))
        .map(OrbitDistance::getDistanceGm)
        .toList();
  }

  private StarSystem starSystem(int uexId, String name, boolean live) {
    StarSystem system = new StarSystem();
    system.setIdSystem(uexId);
    system.setName(name);
    system.setIsAvailableLive(live);
    return starSystemRepository.save(system);
  }

  private Orbit orbit(int uexId, String name) {
    Orbit orbit = new Orbit();
    orbit.setIdOrbit(uexId);
    orbit.setName(name);
    return orbitRepository.save(orbit);
  }
}
