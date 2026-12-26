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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpEdge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraphSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serves the system graph from the edges {@link UexJumpPointSyncService} stores. A gateway lies in
 * the star system of its orbit, whatever the stored edge says, so an orbit is one gateway in every
 * edge.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredSystemGraph implements SystemGraphSource {

  private static final Comparator<JumpEdge> BY_SYSTEMS =
      Comparator.comparing((JumpEdge edge) -> edge.from().starSystemName())
          .thenComparing(edge -> edge.to().starSystemName());

  private final JumpPointEdgeRepository edgeRepository;
  private final StarSystemRepository starSystemRepository;

  @NotNull
  @Override
  public SystemGraph current() {
    List<StarSystem> systems = starSystemRepository.findAll(Sort.by("id"));
    StarSystemNames names = StarSystemNames.of(systems);
    Map<UUID, String> nameById =
        systems.stream()
            .filter(system -> system.getName() != null)
            .collect(Collectors.toMap(StarSystem::getId, StarSystem::getName));
    List<JumpPointEdge> stored = edgeRepository.findAllWithOrbits();
    List<JumpEdge> edges = new ArrayList<>();
    for (JumpPointEdge edge : stored) {
      JumpGateway from = gateway(edge.getOriginOrbit(), names, nameById);
      JumpGateway to = gateway(edge.getDestinationOrbit(), names, nameById);
      if (from != null && to != null) {
        edges.add(new JumpEdge(from, to));
      }
    }
    if (edges.size() < stored.size()) {
      log.warn(
          "Left out {} stored jump point(s): an orbit lies in no known star system.",
          stored.size() - edges.size());
    }
    edges.sort(BY_SYSTEMS);
    return new SystemGraph(edges);
  }

  @Nullable
  private static JumpGateway gateway(
      @NotNull Orbit orbit, @NotNull StarSystemNames names, @NotNull Map<UUID, String> nameById) {
    UUID system = names.idOf(orbit.getStarSystemName());
    String name = system == null ? null : nameById.get(system);
    return system == null || name == null
        ? null
        : new JumpGateway(orbit.getId(), orbit.getName(), system, name);
  }
}
