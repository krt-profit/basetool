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

import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexJumpPointDto;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Replaces the stored system graph with the jump tunnels UEX lists (REQ-TRADE-028).
 *
 * <p>Each edge is bound to the synced orbits and star systems by its UEX ids; one that names an
 * unknown orbit or system, a system its orbit does not lie in or its own orbit is skipped and
 * counted. The graph is replaced in one transaction, and only by a complete answer that holds at
 * least one usable edge.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UexJumpPointSyncService {

  private final UexClient uexClient;
  private final JumpPointEdgeRepository edgeRepository;
  private final OrbitRepository orbitRepository;
  private final StarSystemRepository starSystemRepository;
  private final SyncChunkWriter chunkWriter;
  private final ApplicationEventPublisher events;

  /**
   * Fetches the jump points and replaces the stored graph. Holds no transaction across the fetch.
   *
   * @return the number of edges the graph holds
   * @throws IllegalStateException when UEX served no complete list or none of its edges is usable;
   *     the stored graph stays
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public int syncJumpPoints() {
    UexClient.FetchResult<UexJumpPointDto> fetched = uexClient.getJumpPoints();
    if (!fetched.complete() || fetched.data().isEmpty()) {
      throw new IllegalStateException(
          "UEX served no complete jump-point list; the stored system graph stays");
    }
    Replacement replacement = chunkWriter.inNewTransaction(() -> replaceGraph(fetched.data()));
    chunkWriter.recordApplied((long) replacement.inserted() + replacement.deleted());
    chunkWriter.recordSkipped(replacement.skipped());
    log.info(
        "Finished UEX jump-point sync: {} edge(s), {} added, {} removed, {} skipped.",
        replacement.edges(),
        replacement.inserted(),
        replacement.deleted(),
        replacement.skipped());
    return replacement.edges();
  }

  /**
   * Diffs the listed edges against the stored ones and writes the difference.
   *
   * @param rows the complete UEX list
   * @return what changed
   */
  @NotNull
  private Replacement replaceGraph(@NotNull List<UexJumpPointDto> rows) {
    Gateways gateways =
        Gateways.of(
            orbitRepository.findAll(Sort.by("id")), starSystemRepository.findAll(Sort.by("id")));
    Set<EdgeKey> listed = new LinkedHashSet<>();
    int skipped = 0;
    for (UexJumpPointDto row : rows) {
      EdgeKey key = resolve(row, gateways);
      if (key != null) {
        listed.add(key);
      } else {
        skipped++;
        log.warn(
            "Skipping UEX jump point {}: orbits {} and {} or systems {} and {} are unknown, do not"
                + " belong together or are the same orbit.",
            row.id(),
            row.idOrbitOrigin(),
            row.idOrbitDestination(),
            row.idStarSystemOrigin(),
            row.idStarSystemDestination());
      }
    }
    if (listed.isEmpty()) {
      throw new IllegalStateException(
          "None of the "
              + rows.size()
              + " UEX jump points joins two known orbits; the stored system graph stays");
    }

    Set<EdgeKey> missing = new LinkedHashSet<>(listed);
    List<JumpPointEdge> unlisted = new ArrayList<>();
    for (JumpPointEdge stored : edgeRepository.findAll()) {
      if (!missing.remove(EdgeKey.of(stored))) {
        unlisted.add(stored);
      }
    }
    if (!unlisted.isEmpty()) {
      edgeRepository.deleteAllInBatch(unlisted);
    }
    if (!missing.isEmpty()) {
      edgeRepository.saveAll(missing.stream().map(this::newEdge).toList());
    }
    events.publishEvent(new TravelDataChangedEvent());
    return new Replacement(listed.size(), missing.size(), unlisted.size(), skipped);
  }

  /**
   * Resolves one listed edge to local ids.
   *
   * @param row the UEX row
   * @param gateways the known orbits and star systems
   * @return the edge's key, or {@code null} when an orbit or a system is unknown, an orbit lies in
   *     another system or both orbits are the same
   */
  @Nullable
  private static EdgeKey resolve(@NotNull UexJumpPointDto row, @NotNull Gateways gateways) {
    UUID originSystem = gateways.systems().get(row.idStarSystemOrigin());
    UUID originOrbit = gateways.orbitIn(originSystem, row.idOrbitOrigin());
    UUID destinationSystem = gateways.systems().get(row.idStarSystemDestination());
    UUID destinationOrbit = gateways.orbitIn(destinationSystem, row.idOrbitDestination());
    if (originSystem == null
        || originOrbit == null
        || destinationSystem == null
        || destinationOrbit == null
        || originOrbit.equals(destinationOrbit)) {
      return null;
    }
    return new EdgeKey(originSystem, originOrbit, destinationSystem, destinationOrbit);
  }

  @NotNull
  private JumpPointEdge newEdge(@NotNull EdgeKey key) {
    JumpPointEdge edge = new JumpPointEdge();
    edge.setOriginStarSystem(starSystemRepository.getReferenceById(key.originSystem()));
    edge.setOriginOrbit(orbitRepository.getReferenceById(key.originOrbit()));
    edge.setDestinationStarSystem(starSystemRepository.getReferenceById(key.destinationSystem()));
    edge.setDestinationOrbit(orbitRepository.getReferenceById(key.destinationOrbit()));
    return edge;
  }

  /**
   * The synced orbits and star systems an edge can name.
   *
   * @param orbits the orbits by UEX id
   * @param systems the local star-system ids by UEX id
   * @param names the star systems by name
   */
  private record Gateways(
      @NotNull Map<Integer, Orbit> orbits,
      @NotNull Map<Integer, UUID> systems,
      @NotNull StarSystemNames names) {

    @NotNull
    static Gateways of(@NotNull List<Orbit> orbits, @NotNull List<StarSystem> systems) {
      return new Gateways(
          orbits.stream()
              .filter(orbit -> orbit.getIdOrbit() != null)
              .collect(Collectors.toMap(Orbit::getIdOrbit, Function.identity())),
          systems.stream()
              .filter(system -> system.getIdSystem() != null)
              .collect(Collectors.toMap(StarSystem::getIdSystem, StarSystem::getId)),
          StarSystemNames.of(systems));
    }

    /** Finds the orbit with a UEX id if it lies in the star system. */
    @Nullable
    UUID orbitIn(@Nullable UUID starSystemId, @Nullable Integer uexId) {
      Orbit orbit = orbits.get(uexId);
      return orbit != null
              && starSystemId != null
              && starSystemId.equals(names.idOf(orbit.getStarSystemName()))
          ? orbit.getId()
          : null;
    }
  }

  /**
   * What identifies an edge: its two gateways and the systems they lie in.
   *
   * @param originSystem the local id of the system the edge leads from
   * @param originOrbit the local id of the gateway orbit it leads from
   * @param destinationSystem the local id of the system it leads to
   * @param destinationOrbit the local id of the gateway orbit it leads to
   */
  private record EdgeKey(
      @NotNull UUID originSystem,
      @NotNull UUID originOrbit,
      @NotNull UUID destinationSystem,
      @NotNull UUID destinationOrbit) {

    static EdgeKey of(@NotNull JumpPointEdge edge) {
      return new EdgeKey(
          edge.getOriginStarSystem().getId(),
          edge.getOriginOrbit().getId(),
          edge.getDestinationStarSystem().getId(),
          edge.getDestinationOrbit().getId());
    }
  }

  /**
   * What one run did to the graph.
   *
   * @param edges the edges the graph now holds
   * @param inserted the edges added
   * @param deleted the stored edges UEX no longer lists
   * @param skipped the listed edges the graph cannot hold
   */
  private record Replacement(int edges, int inserted, int deleted, int skipped) {}
}
