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

package de.greluc.krt.profit.basetool.backend.travel.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.kernel.RequestSets;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route must not fly through (REQ-TRADE-029). A connection the system graph does not hold
 * and a star system no place lies in have no effect; neither is refused.
 *
 * @param connections the avoided jump connections, none when left out
 * @param starSystemIds the avoided star systems, none when left out
 */
public record RouteAvoidances(
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED)
        Set<@NotNull @Valid AvoidedConnection> connections,
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> starSystemIds) {

  /** The avoidances of a fresh form: none. */
  public static final RouteAvoidances DEFAULT = new RouteAvoidances(Set.of(), Set.of());

  /** Copies the lists and fills in what the request leaves out. */
  public RouteAvoidances {
    connections = RequestSets.copyOr(connections, Set.of());
    starSystemIds = RequestSets.copyOr(starSystemIds, Set.of());
  }

  /**
   * Finds the avoided connections in the system graph, passing over those it does not hold. The
   * star systems are handed on as they are.
   *
   * @param graph the jump tunnels there are
   * @return the avoidances the travel model takes
   */
  public Avoidances in(SystemGraph graph) {
    return new Avoidances(
        graph.connections().stream()
            .filter(connection ->
                connections.stream()
                    .anyMatch(asked ->
                        asked.isBetween(
                            connection.first().orbitId(), connection.second().orbitId())))
            .collect(Collectors.toSet()),
        starSystemIds);
  }
}
