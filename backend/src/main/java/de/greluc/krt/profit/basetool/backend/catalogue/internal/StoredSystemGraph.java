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
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves the system graph from the edges {@link UexJumpPointSyncService} stores. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class StoredSystemGraph implements SystemGraphSource {

  private final JumpPointEdgeRepository edgeRepository;

  @NotNull
  @Override
  public SystemGraph current() {
    return new SystemGraph(
        edgeRepository.findAllWithGateways().stream()
            .map(edge ->
                new JumpEdge(
                    gateway(edge.getOriginOrbit(), edge.getOriginStarSystem()),
                    gateway(edge.getDestinationOrbit(), edge.getDestinationStarSystem())))
            .toList());
  }

  private static JumpGateway gateway(@NotNull Orbit orbit, @NotNull StarSystem starSystem) {
    return new JumpGateway(
        orbit.getId(), orbit.getName(), starSystem.getId(), starSystem.getName());
  }
}
