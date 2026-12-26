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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraphSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexJumpPointDto;
import de.greluc.krt.profit.basetool.backend.service.RecordingTransactionManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs {@link UexJumpPointSyncService} and {@link SystemGraphSource} against the Flyway-built
 * schema: a synced graph reads back with its gateways and systems, and a failed run leaves it as it
 * was (REQ-TRADE-028).
 */
@SpringBootTest
@Transactional
class StoredSystemGraphIntegrationTest {

  /** UEX ids far above anything the seed data carries. */
  private static final int TEST_UEX_ID = 991_000;

  @Autowired private JumpPointEdgeRepository edgeRepository;
  @Autowired private OrbitRepository orbitRepository;
  @Autowired private StarSystemRepository starSystemRepository;
  @Autowired private SystemGraphSource systemGraph;

  private final UexClient uexClient = mock(UexClient.class);

  private UexJumpPointSyncService service;
  private StarSystem alpha;
  private StarSystem beta;
  private Orbit alphaGateway;
  private Orbit betaGateway;

  @BeforeEach
  void setUp() {
    alpha = starSystem(TEST_UEX_ID + 1, "Graph-Test-Alpha");
    beta = starSystem(TEST_UEX_ID + 2, "Graph-Test-Beta");
    alphaGateway = orbit(TEST_UEX_ID + 1, "Graph-Test-Gateway-In-Alpha", alpha);
    betaGateway = orbit(TEST_UEX_ID + 2, "Graph-Test-Gateway-In-Beta", beta);
    service =
        new UexJumpPointSyncService(
            uexClient,
            edgeRepository,
            orbitRepository,
            starSystemRepository,
            new SyncChunkWriter(new RecordingTransactionManager(), new SyncRunProgress()),
            mock(ApplicationEventPublisher.class));
  }

  @Test
  @DisplayName("a synced edge reads back with its gateway orbits and their systems")
  void aSyncedGraphReadsBack() {
    when(uexClient.getJumpPoints()).thenReturn(UexClient.FetchResult.of(bothDirections()));

    service.syncJumpPoints();
    edgeRepository.flush();

    List<JumpEdge> edges = systemGraph.current().edges();
    assertThat(edges).hasSize(2);
    JumpEdge outbound = edges.getFirst();
    assertThat(outbound.from().orbitId()).isEqualTo(alphaGateway.getId());
    assertThat(outbound.from().orbitName()).isEqualTo(alphaGateway.getName());
    assertThat(outbound.from().starSystemId()).isEqualTo(alpha.getId());
    assertThat(outbound.from().starSystemName()).isEqualTo(alpha.getName());
    assertThat(outbound.to().orbitId()).isEqualTo(betaGateway.getId());
    assertThat(outbound.to().starSystemId()).isEqualTo(beta.getId());
    assertThat(systemGraph.current().connections()).hasSize(1);
  }

  @Test
  @DisplayName("a gateway lies in the system of its orbit, whatever the stored edge says")
  void theOrbitDecidesWhereAGatewayLies() {
    edgeRepository.saveAndFlush(edge());
    StarSystem elsewhere = starSystem(TEST_UEX_ID + 3, "Graph-Test-Gamma");
    JumpPointEdge wrong = new JumpPointEdge();
    wrong.setOriginStarSystem(elsewhere);
    wrong.setOriginOrbit(betaGateway);
    wrong.setDestinationStarSystem(alpha);
    wrong.setDestinationOrbit(alphaGateway);
    edgeRepository.saveAndFlush(wrong);

    SystemGraph graph = systemGraph.current();

    assertThat(graph.edges()).hasSize(2);
    assertThat(graph.edges().getLast().from()).isEqualTo(graph.edges().getFirst().to());
    assertThat(graph.connections()).hasSize(1);
  }

  @Test
  @DisplayName("a stored edge at an orbit in no known system is left out")
  void anOrbitInNoKnownSystemIsNoGateway() {
    betaGateway.setStarSystemName("Graph-Test-Nowhere");
    edgeRepository.saveAndFlush(edge());

    assertThat(systemGraph.current().edges()).isEmpty();
  }

  @Test
  @DisplayName("a failed run leaves the stored graph as it was")
  void aFailedRunKeepsTheStoredGraph() {
    when(uexClient.getJumpPoints())
        .thenReturn(UexClient.FetchResult.of(bothDirections()))
        .thenReturn(UexClient.FetchResult.partial(List.of()));
    service.syncJumpPoints();
    edgeRepository.flush();
    List<JumpEdge> before = systemGraph.current().edges();

    assertThatThrownBy(service::syncJumpPoints).isInstanceOf(IllegalStateException.class);

    assertThat(systemGraph.current().edges()).isEqualTo(before);
  }

  @Test
  @DisplayName("the schema holds one edge per ordered gateway pair")
  void theSchemaRefusesASecondEdgeBetweenTheSameGateways() {
    edgeRepository.saveAndFlush(edge());

    JumpPointEdge second = edge();
    assertThatThrownBy(() -> edgeRepository.saveAndFlush(second))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private List<UexJumpPointDto> bothDirections() {
    return List.of(
        new UexJumpPointDto(
            1,
            alpha.getIdSystem(),
            beta.getIdSystem(),
            alphaGateway.getIdOrbit(),
            betaGateway.getIdOrbit()),
        new UexJumpPointDto(
            2,
            beta.getIdSystem(),
            alpha.getIdSystem(),
            betaGateway.getIdOrbit(),
            alphaGateway.getIdOrbit()));
  }

  private JumpPointEdge edge() {
    JumpPointEdge edge = new JumpPointEdge();
    edge.setOriginStarSystem(alpha);
    edge.setOriginOrbit(alphaGateway);
    edge.setDestinationStarSystem(beta);
    edge.setDestinationOrbit(betaGateway);
    return edge;
  }

  private StarSystem starSystem(int uexId, String name) {
    StarSystem system = new StarSystem();
    system.setIdSystem(uexId);
    system.setName(name);
    return starSystemRepository.save(system);
  }

  private Orbit orbit(int uexId, String name, StarSystem system) {
    Orbit orbit = new Orbit();
    orbit.setIdOrbit(uexId);
    orbit.setName(name);
    orbit.setStarSystemName(system.getName());
    return orbitRepository.save(orbit);
  }
}
