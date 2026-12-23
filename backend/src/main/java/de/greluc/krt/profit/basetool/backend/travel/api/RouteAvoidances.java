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
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route must not fly through (REQ-TRADE-029). A connection or system the system graph no
 * longer holds has no effect.
 *
 * @param connections the avoided jump connections, none when left out
 * @param starSystemIds the avoided star systems, none when left out
 */
public record RouteAvoidances(
    @Unmodifiable @Size(max = MAX_LISTED) Set<@NotNull @Valid AvoidedConnection> connections,
    @Unmodifiable @Size(max = MAX_LISTED) Set<@NotNull UUID> starSystemIds) {

  /** The most entries one of the lists may hold. */
  public static final int MAX_LISTED = 500;

  /** The avoidances of a fresh form: none. */
  public static final RouteAvoidances DEFAULT = new RouteAvoidances(Set.of(), Set.of());

  /** Copies the lists and fills in what the request leaves out. */
  public RouteAvoidances {
    connections = copyOf(connections);
    starSystemIds = copyOf(starSystemIds);
  }

  /** Copies a list as it is, so the validation finds a null in it. */
  private static <T> Set<T> copyOf(@Nullable Set<T> given) {
    return given == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(given));
  }

  /**
   * Finds what is avoided in the system graph, passing over what the graph does not hold.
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
