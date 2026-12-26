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

import de.greluc.krt.profit.basetool.backend.catalogue.api.UexKeyRef;
import de.greluc.krt.profit.basetool.backend.catalogue.api.events.TravelDataChangedEvent;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.uex.UexOrbitDistanceDto;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores the orbit-to-orbit distances UEX lists for every ordered pair of live star systems, a
 * system with itself included (REQ-TRADE-010).
 *
 * <p>Every pair is fetched before anything is written, and all pairs are written in one
 * transaction: a pair that could not be read fails the run and changes nothing. A pair UEX answers
 * with an empty list keeps its stored distances. A row with an unknown orbit or without a distance
 * is skipped and counted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UexOrbitDistanceSyncService {

  private final UexClient uexClient;
  private final OrbitDistanceRepository distanceRepository;
  private final OrbitRepository orbitRepository;
  private final StarSystemRepository starSystemRepository;
  private final SyncChunkWriter chunkWriter;
  private final ApplicationEventPublisher events;

  /**
   * Fetches the distances of every system pair and stores them. Holds no transaction across the
   * fetches.
   *
   * @return the number of distances UEX listed between known orbits, each now stored
   * @throws IllegalStateException when a pair could not be read completely, or no pair lists a
   *     distance between known orbits; the stored distances stay
   */
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public int syncOrbitDistances() {
    List<PairDistances> pairs = fetchEveryPair();
    Replacement replacement = chunkWriter.inNewTransaction(() -> store(pairs));
    chunkWriter.recordApplied(
        (long) replacement.inserted() + replacement.updated() + replacement.deleted());
    chunkWriter.recordSkipped(replacement.skipped());
    log.info(
        "Finished UEX orbit-distance sync: {} distance(s) over {} system pair(s), {} added, {}"
            + " changed, {} removed, {} skipped.",
        replacement.listed(),
        pairs.size(),
        replacement.inserted(),
        replacement.updated(),
        replacement.deleted(),
        replacement.skipped());
    return replacement.listed();
  }

  @NotNull
  private List<PairDistances> fetchEveryPair() {
    List<UexKeyRef> systems = starSystemRepository.findLiveUexRefs();
    List<PairDistances> pairs = new ArrayList<>();
    for (UexKeyRef origin : systems) {
      for (UexKeyRef destination : systems) {
        UexClient.FetchResult<UexOrbitDistanceDto> fetched =
            uexClient.getOrbitDistances(origin.getUexId(), destination.getUexId());
        if (!fetched.complete()) {
          throw new IllegalStateException(
              "UEX served no complete orbit-distance list from system "
                  + origin.getUexId()
                  + " to system "
                  + destination.getUexId()
                  + "; the stored distances stay");
        }
        pairs.add(
            new PairDistances(new SystemPair(origin.getId(), destination.getId()), fetched.data()));
      }
    }
    return pairs;
  }

  /**
   * Writes the difference between the listed and the stored distances.
   *
   * @param pairs the complete answers of every system pair
   * @return what changed
   */
  @NotNull
  private Replacement store(@NotNull List<PairDistances> pairs) {
    Map<Integer, UUID> orbits = UexMatrixLookups.byUexId(orbitRepository.findUexRefs());
    Map<OrbitPair, Distance> missing = new LinkedHashMap<>();
    Set<SystemPair> answered = new HashSet<>();
    int skipped = 0;
    for (PairDistances pair : pairs) {
      for (UexOrbitDistanceDto row : pair.rows()) {
        OrbitPair key = resolve(row, orbits);
        if (key == null) {
          skipped++;
        } else {
          missing.put(key, new Distance(pair.systems(), row.distance()));
          answered.add(pair.systems());
        }
      }
    }
    if (missing.isEmpty()) {
      throw new IllegalStateException(
          "UEX listed no distance between known orbits for any of "
              + pairs.size()
              + " system pair(s); the stored distances stay");
    }

    final int listed = missing.size();
    int updated = 0;
    List<UUID> unlisted = new ArrayList<>();
    for (OrbitDistance stored : distanceRepository.findAll()) {
      Distance distance = missing.remove(OrbitPair.of(stored));
      if (distance != null) {
        if (!distance.equals(Distance.of(stored))) {
          apply(distance, stored);
          updated++;
        }
      } else if (answered.contains(SystemPair.of(stored))) {
        unlisted.add(stored.getId());
      }
    }
    if (!unlisted.isEmpty()) {
      distanceRepository.deleteAllByIdInBatch(unlisted);
    }
    if (!missing.isEmpty()) {
      distanceRepository.saveAll(
          missing.entrySet().stream()
              .map(entry -> newDistance(entry.getKey(), entry.getValue()))
              .toList());
    }
    events.publishEvent(new TravelDataChangedEvent());
    return new Replacement(listed, missing.size(), updated, unlisted.size(), skipped);
  }

  /**
   * Resolves one listed row to local orbit ids.
   *
   * @param row the UEX row
   * @param orbits orbit id by UEX id
   * @return the two orbits, or {@code null} when one is unknown or the row states no distance
   */
  @Nullable
  private static OrbitPair resolve(
      @NotNull UexOrbitDistanceDto row, @NotNull Map<Integer, UUID> orbits) {
    UUID origin = orbits.get(row.idOrbitOrigin());
    UUID destination = orbits.get(row.idOrbitDestination());
    if (origin == null || destination == null || row.distance() == null || row.distance() < 0) {
      log.debug(
          "Skipping UEX orbit distance {}: orbit {} or {} is unknown, or it states no distance.",
          row.id(),
          row.idOrbitOrigin(),
          row.idOrbitDestination());
      return null;
    }
    return new OrbitPair(origin, destination);
  }

  @NotNull
  private OrbitDistance newDistance(@NotNull OrbitPair orbits, @NotNull Distance distance) {
    OrbitDistance entity = new OrbitDistance();
    entity.setOriginOrbit(orbitRepository.getReferenceById(orbits.origin()));
    entity.setDestinationOrbit(orbitRepository.getReferenceById(orbits.destination()));
    apply(distance, entity);
    return entity;
  }

  private void apply(@NotNull Distance distance, @NotNull OrbitDistance entity) {
    SystemPair systems = distance.systems();
    entity.setOriginStarSystem(starSystemRepository.getReferenceById(systems.origin()));
    entity.setDestinationStarSystem(starSystemRepository.getReferenceById(systems.destination()));
    entity.setDistanceGm(distance.gm());
  }

  /**
   * An ordered pair of star systems.
   *
   * @param origin the local id of the system the distances start in
   * @param destination the local id of the system they end in
   */
  private record SystemPair(@NotNull UUID origin, @NotNull UUID destination) {

    static SystemPair of(@NotNull OrbitDistance distance) {
      return new SystemPair(
          distance.getOriginStarSystem().getId(), distance.getDestinationStarSystem().getId());
    }
  }

  /**
   * What UEX listed for one ordered pair of systems.
   *
   * @param systems the pair
   * @param rows the complete list, possibly empty
   */
  private record PairDistances(
      @NotNull SystemPair systems, @NotNull List<UexOrbitDistanceDto> rows) {}

  /**
   * An ordered pair of orbits.
   *
   * @param origin the local id of the orbit the distance starts at
   * @param destination the local id of the orbit it ends at
   */
  private record OrbitPair(@NotNull UUID origin, @NotNull UUID destination) {

    static OrbitPair of(@NotNull OrbitDistance distance) {
      return new OrbitPair(
          distance.getOriginOrbit().getId(), distance.getDestinationOrbit().getId());
    }
  }

  /**
   * A distance and the systems its two orbits lie in.
   *
   * @param systems the ordered pair of systems
   * @param gm the distance in whole gigametres
   */
  private record Distance(@NotNull SystemPair systems, int gm) {

    static Distance of(@NotNull OrbitDistance distance) {
      return new Distance(SystemPair.of(distance), distance.getDistanceGm());
    }
  }

  /**
   * What one run did to the stored distances.
   *
   * @param listed the distances UEX listed between known orbits
   * @param inserted the distances added
   * @param updated the stored distances with a new value
   * @param deleted the stored distances UEX no longer lists
   * @param skipped the listed rows with an unknown orbit or without a distance
   */
  private record Replacement(int listed, int inserted, int updated, int deleted, int skipped) {}
}
