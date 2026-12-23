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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.SystemGraph;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteQuery;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.travel.api.Avoidances;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/** Takes the avoided places out of a request and refuses one whose terminals are cut off. */
@Component
@RequiredArgsConstructor
class RouteReachability {

  private final TradeCatalogueReader catalogue;

  /**
   * Finds what a request avoids in the system graph, passing over what the graph does not hold.
   *
   * @param avoided what the request avoids
   * @param graph the jump tunnels there are
   * @return the avoidances the travel model takes
   */
  @NotNull
  static Avoidances avoidancesOf(@NotNull RouteAvoidances avoided, @NotNull SystemGraph graph) {
    return new Avoidances(
        graph.connections().stream()
            .filter(connection ->
                avoided.connections().stream()
                    .anyMatch(asked ->
                        asked.isBetween(
                            connection.first().orbitId(), connection.second().orbitId())))
            .collect(Collectors.toSet()),
        avoided.starSystemIds());
  }

  /**
   * Finds what a request avoids and nobody knows any more, so that it has no effect.
   *
   * @param avoided what the request avoids
   * @param graph the jump tunnels there are
   * @param liveSystems the star systems there are, with or without a tunnel
   * @return the connections and systems without an effect
   */
  @NotNull
  static RouteAvoidances vanished(
      @NotNull RouteAvoidances avoided,
      @NotNull SystemGraph graph,
      @NotNull Set<UUID> liveSystems) {
    Set<UUID> systems =
        Stream.concat(
                liveSystems.stream(),
                graph.edges().stream()
                    .flatMap(
                        edge -> Stream.of(edge.from().starSystemId(), edge.to().starSystemId())))
            .collect(Collectors.toSet());
    return new RouteAvoidances(
        avoided.connections().stream()
            .filter(asked ->
                graph.connections().stream()
                    .noneMatch(connection ->
                        asked.isBetween(
                            connection.first().orbitId(), connection.second().orbitId())))
            .collect(Collectors.toSet()),
        avoided.starSystemIds().stream()
            .filter(system -> !systems.contains(system))
            .collect(Collectors.toSet()));
  }

  /**
   * Excludes the terminals the avoidances take out. A forced terminal at an avoided gateway is
   * dropped like any other excluded one; a named terminal in an avoided system is refused.
   *
   * @param query the query
   * @param conditions under which conditions its legs are flown
   * @param snapshot the current data
   * @param geometry the travel geometry
   * @return the query with every excluded terminal
   * @throws TradeRouteProblemException when the start, the end and the forced terminals cannot all
   *     reach each other
   */
  @NotNull
  RouteQuery restrict(
      @NotNull RouteQuery query,
      @NotNull TravelConditions conditions,
      @NotNull RouteSnapshot snapshot,
      @NotNull TravelGeometry geometry) {
    Avoidances avoided = conditions.avoided();
    Set<UUID> atGateways =
        geometry.avoidedTerminals(new Avoidances(avoided.connections(), Set.of()));
    RouteQuery open =
        query.withForcedTerminalIds(
            query.forcedTerminalIds().stream()
                .filter(terminal -> !atGateways.contains(terminal))
                .collect(Collectors.toSet()));
    requireReachable(open, conditions, snapshot, geometry);
    Set<UUID> excluded = new HashSet<>(geometry.avoidedTerminals(avoided));
    excluded.retainAll(snapshot.terminals().keySet());
    excluded.addAll(query.excludedTerminalIds());
    return open.withExcludedTerminalIds(excluded);
  }

  private void requireReachable(
      @NotNull RouteQuery query,
      @NotNull TravelConditions conditions,
      @NotNull RouteSnapshot snapshot,
      @NotNull TravelGeometry geometry) {
    List<UUID> systems =
        Stream.of(
                Stream.ofNullable(query.startTerminalId()),
                Stream.ofNullable(query.endTerminalId()),
                query.forcedTerminalIds().stream().sorted())
            .flatMap(terminals -> terminals)
            .flatMap(terminal -> Stream.ofNullable(snapshot.terminals().get(terminal)))
            .map(RouteTerminal::starSystemId)
            .flatMap(Stream::ofNullable)
            .distinct()
            .toList();
    List<UUID> unreachable = geometry.unreachableSystems(systems, conditions);
    if (!unreachable.isEmpty()) {
      Map<UUID, String> names = catalogue.starSystemNames(Set.copyOf(unreachable));
      throw TradeRouteProblemException.unreachable(
          unreachable.stream().flatMap(system -> Stream.ofNullable(names.get(system))).toList());
    }
  }
}
