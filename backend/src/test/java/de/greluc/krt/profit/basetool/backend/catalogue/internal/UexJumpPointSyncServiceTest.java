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
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexJumpPointDto;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;

/**
 * Unit tests for {@link UexJumpPointSyncService}: the graph is replaced by a complete answer only,
 * and an edge with an unknown gateway orbit is skipped and counted (REQ-TRADE-028).
 */
@ExtendWith(MockitoExtension.class)
class UexJumpPointSyncServiceTest {

  private static final int STANTON = 68;
  private static final int PYRO = 64;
  private static final int PYRO_GATEWAY = 360;
  private static final int STANTON_GATEWAY = 398;
  private static final int UNKNOWN_ORBIT = 999;

  private static final UexJumpPointDto OUTBOUND =
      new UexJumpPointDto(1, STANTON, PYRO, PYRO_GATEWAY, STANTON_GATEWAY);
  private static final UexJumpPointDto INBOUND =
      new UexJumpPointDto(2, PYRO, STANTON, STANTON_GATEWAY, PYRO_GATEWAY);

  private final StarSystem stanton = starSystem(STANTON, "Stanton");
  private final StarSystem pyro = starSystem(PYRO, "Pyro");
  private final Orbit pyroGateway = orbit(PYRO_GATEWAY, "Stanton");
  private final Orbit stantonGateway = orbit(STANTON_GATEWAY, "Pyro");

  @Mock private UexClient uexClient;
  @Mock private JumpPointEdgeRepository edgeRepository;
  @Mock private OrbitRepository orbitRepository;
  @Mock private StarSystemRepository starSystemRepository;
  @Mock private ApplicationEventPublisher events;

  @Captor private ArgumentCaptor<Iterable<JumpPointEdge>> saved;
  @Captor private ArgumentCaptor<Iterable<JumpPointEdge>> deleted;

  private final SyncRunProgress progress = new SyncRunProgress();
  private SyncRunProgress.Snapshot run;
  private UexJumpPointSyncService service;

  @BeforeEach
  void setUp() {
    run = progress.begin(UUID.randomUUID());
    service =
        new UexJumpPointSyncService(
            uexClient,
            edgeRepository,
            orbitRepository,
            starSystemRepository,
            new SyncChunkWriter(new RecordingTransactionManager(), progress),
            events);
    lenient()
        .when(orbitRepository.findAll(any(Sort.class)))
        .thenReturn(List.of(pyroGateway, stantonGateway));
    lenient()
        .when(starSystemRepository.findAll(any(Sort.class)))
        .thenReturn(List.of(stanton, pyro));
    for (Orbit orbit : List.of(pyroGateway, stantonGateway)) {
      lenient().when(orbitRepository.getReferenceById(orbit.getId())).thenReturn(orbit);
    }
    for (StarSystem system : List.of(stanton, pyro)) {
      lenient().when(starSystemRepository.getReferenceById(system.getId())).thenReturn(system);
    }
  }

  @AfterEach
  void endRun() {
    progress.end();
  }

  @Test
  @DisplayName("each edge is stored between its two gateway orbits")
  void bindsEachEdgeToItsGatewayOrbits() {
    when(uexClient.getJumpPoints())
        .thenReturn(UexClient.FetchResult.of(List.of(OUTBOUND, INBOUND)));
    when(edgeRepository.findAll()).thenReturn(List.of());

    assertThat(service.syncJumpPoints()).isEqualTo(2);

    verify(edgeRepository).saveAll(saved.capture());
    assertThat(saved.getValue())
        .extracting(
            edge -> edge.getOriginOrbit().getId(), edge -> edge.getDestinationOrbit().getId())
        .containsExactly(
            tuple(pyroGateway.getId(), stantonGateway.getId()),
            tuple(stantonGateway.getId(), pyroGateway.getId()));
    assertThat(run.getApplied()).isEqualTo(2);
    assertThat(run.getSkipped()).isZero();
  }

  @Test
  @DisplayName("an edge with an unknown orbit is skipped and counted, the others are stored")
  void skipsAndCountsAnEdgeWithAnUnknownOrbit() {
    when(uexClient.getJumpPoints())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(
                    OUTBOUND,
                    new UexJumpPointDto(3, STANTON, PYRO, UNKNOWN_ORBIT, STANTON_GATEWAY))));
    when(edgeRepository.findAll()).thenReturn(List.of());

    assertThat(service.syncJumpPoints()).isEqualTo(1);

    verify(edgeRepository).saveAll(saved.capture());
    assertThat(saved.getValue()).hasSize(1);
    assertThat(run.getSkipped()).isEqualTo(1);
  }

  @Test
  @DisplayName("an edge from an orbit to itself is skipped and counted, the others are stored")
  void skipsAndCountsAnEdgeWithinOneOrbit() {
    when(uexClient.getJumpPoints())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(
                    new UexJumpPointDto(3, STANTON, PYRO, PYRO_GATEWAY, PYRO_GATEWAY), OUTBOUND)));
    when(edgeRepository.findAll()).thenReturn(List.of());

    assertThat(service.syncJumpPoints()).isEqualTo(1);

    verify(edgeRepository).saveAll(saved.capture());
    assertThat(saved.getValue())
        .extracting(edge -> edge.getDestinationOrbit().getId())
        .containsExactly(stantonGateway.getId());
    assertThat(run.getSkipped()).isEqualTo(1);
  }

  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"Pyro", "Nowhere"})
  @DisplayName("an edge whose orbit lies in another system or in none is skipped and counted")
  void skipsAndCountsAnEdgeWithAnotherSystem(String ownSystem) {
    pyroGateway.setStarSystemName(ownSystem);
    Orbit other = orbit(500, "stanton");
    when(orbitRepository.findAll(any(Sort.class)))
        .thenReturn(List.of(pyroGateway, stantonGateway, other));
    when(orbitRepository.getReferenceById(other.getId())).thenReturn(other);
    when(uexClient.getJumpPoints())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(
                    OUTBOUND,
                    INBOUND,
                    new UexJumpPointDto(3, STANTON, PYRO, 500, STANTON_GATEWAY))));
    when(edgeRepository.findAll()).thenReturn(List.of());

    assertThat(service.syncJumpPoints()).isEqualTo(1);

    verify(edgeRepository).saveAll(saved.capture());
    assertThat(saved.getValue())
        .extracting(edge -> edge.getOriginOrbit().getId())
        .containsExactly(other.getId());
    assertThat(run.getSkipped()).isEqualTo(2);
  }

  @Test
  @DisplayName("of two edges between the same orbits the one with their systems is stored")
  void keepsTheTrueOneOfTwoEdgesBetweenTheSameOrbits() {
    when(uexClient.getJumpPoints())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(
                    new UexJumpPointDto(3, PYRO, STANTON, PYRO_GATEWAY, STANTON_GATEWAY),
                    OUTBOUND)));
    when(edgeRepository.findAll()).thenReturn(List.of());

    assertThat(service.syncJumpPoints()).isEqualTo(1);

    verify(edgeRepository).saveAll(saved.capture());
    assertThat(saved.getValue())
        .extracting(edge -> edge.getOriginStarSystem().getId())
        .containsExactly(stanton.getId());
    assertThat(run.getSkipped()).isEqualTo(1);
  }

  @Test
  @DisplayName("a stored edge stays, one UEX no longer lists is removed")
  void replacesTheStoredGraph() {
    JumpPointEdge kept = edge(stanton, pyroGateway, pyro, stantonGateway);
    JumpPointEdge gone = edge(pyro, stantonGateway, stanton, pyroGateway);
    when(uexClient.getJumpPoints()).thenReturn(UexClient.FetchResult.of(List.of(OUTBOUND)));
    when(edgeRepository.findAll()).thenReturn(List.of(kept, gone));

    assertThat(service.syncJumpPoints()).isEqualTo(1);

    verify(edgeRepository).deleteAllInBatch(deleted.capture());
    assertThat(deleted.getValue()).containsExactly(gone);
    verify(edgeRepository, never()).saveAll(any());
    assertThat(run.getApplied()).isEqualTo(1);
  }

  @Test
  @DisplayName("an unchanged graph writes nothing and ends the run unchanged")
  void anUnchangedGraphWritesNothing() {
    when(uexClient.getJumpPoints()).thenReturn(UexClient.FetchResult.of(List.of(OUTBOUND)));
    when(edgeRepository.findAll())
        .thenReturn(List.of(edge(stanton, pyroGateway, pyro, stantonGateway)));

    assertThat(service.syncJumpPoints()).isEqualTo(1);

    verify(edgeRepository, never()).saveAll(any());
    verify(edgeRepository, never()).deleteAllInBatch(any());
    assertThat(run.status()).isEqualTo(SyncRunStatus.UNCHANGED);
  }

  @Test
  @DisplayName("a failed fetch keeps the last graph and fails the run")
  void aFailedFetchKeepsTheLastGraph() {
    when(uexClient.getJumpPoints())
        .thenReturn(UexClient.FetchResult.partial(new ArrayList<>(List.of(OUTBOUND))));

    assertThatThrownBy(service::syncJumpPoints).isInstanceOf(IllegalStateException.class);

    assertNothingWritten();
  }

  @Test
  @DisplayName("an empty answer keeps the last graph and fails the run")
  void anEmptyAnswerKeepsTheLastGraph() {
    when(uexClient.getJumpPoints()).thenReturn(UexClient.FetchResult.of(List.of()));

    assertThatThrownBy(service::syncJumpPoints).isInstanceOf(IllegalStateException.class);

    assertNothingWritten();
  }

  @Test
  @DisplayName("an answer without one known edge keeps the last graph and fails the run")
  void anAnswerWithoutAKnownEdgeKeepsTheLastGraph() {
    when(uexClient.getJumpPoints())
        .thenReturn(
            UexClient.FetchResult.of(
                List.of(new UexJumpPointDto(3, STANTON, PYRO, UNKNOWN_ORBIT, UNKNOWN_ORBIT))));

    assertThatThrownBy(service::syncJumpPoints).isInstanceOf(IllegalStateException.class);

    assertNothingWritten();
  }

  @Test
  @DisplayName("a replaced graph is announced to the travel model")
  void aReplacedGraphIsAnnounced() {
    when(uexClient.getJumpPoints()).thenReturn(UexClient.FetchResult.of(List.of(OUTBOUND)));
    when(edgeRepository.findAll()).thenReturn(List.of());

    service.syncJumpPoints();

    verify(events).publishEvent(new TravelDataChangedEvent());
  }

  private void assertNothingWritten() {
    verifyNoInteractions(events);
    verify(edgeRepository, never()).saveAll(any());
    verify(edgeRepository, never()).deleteAllInBatch(any());
  }

  private static JumpPointEdge edge(
      StarSystem originSystem, Orbit origin, StarSystem destinationSystem, Orbit destination) {
    JumpPointEdge edge = new JumpPointEdge();
    edge.setOriginStarSystem(originSystem);
    edge.setOriginOrbit(origin);
    edge.setDestinationStarSystem(destinationSystem);
    edge.setDestinationOrbit(destination);
    return edge;
  }

  private static StarSystem starSystem(int uexId, String name) {
    StarSystem system = new StarSystem();
    system.setId(UUID.randomUUID());
    system.setIdSystem(uexId);
    system.setName(name);
    return system;
  }

  private static Orbit orbit(int uexId, String starSystem) {
    Orbit orbit = new Orbit();
    orbit.setId(UUID.randomUUID());
    orbit.setIdOrbit(uexId);
    orbit.setStarSystemName(starSystem);
    return orbit;
  }
}
