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

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeMapLabel;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteLegPoint;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the terminals, commodities and map objects of some routes are called.
 *
 * @param terminals the terminals by id
 * @param commodities the commodities by id
 * @param mapObjects the objects of the starmap a member may see, by id
 * @param bodies the starmap objects of the terminals' moons and planets a member may see, by
 *     terminal
 */
public record RouteNames(
    @NotNull @Unmodifiable Map<UUID, TradeTerminalLabel> terminals,
    @NotNull @Unmodifiable Map<UUID, String> commodities,
    @NotNull @Unmodifiable Map<UUID, TradeMapLabel> mapObjects,
    @NotNull @Unmodifiable Map<UUID, UUID> bodies) {

  /** Copies the maps. */
  public RouteNames {
    terminals = Map.copyOf(terminals);
    commodities = Map.copyOf(commodities);
    mapObjects = Map.copyOf(mapObjects);
    bodies = Map.copyOf(bodies);
  }

  /**
   * Names terminals and commodities where nothing of the starmap shows.
   *
   * @param terminals the terminals by id
   * @param commodities the commodities by id
   */
  public RouteNames(
      @NotNull @Unmodifiable Map<UUID, TradeTerminalLabel> terminals,
      @NotNull @Unmodifiable Map<UUID, String> commodities) {
    this(terminals, commodities, Map.of(), Map.of());
  }

  /**
   * Returns what a terminal is called. One deleted since the data was read shows its id.
   *
   * @param id the terminal
   * @return its label
   */
  @NotNull
  public TradeTerminalLabel terminal(@NotNull UUID id) {
    TradeTerminalLabel label = terminals.get(id);
    return label == null ? new TradeTerminalLabel(id.toString(), null, null, null) : label;
  }

  /**
   * Returns what a commodity is called. One deleted since the data was read shows its id.
   *
   * @param id the commodity
   * @return its name
   */
  @NotNull
  public String commodity(@NotNull UUID id) {
    String name = commodities.get(id);
    return name == null ? id.toString() : name;
  }

  /**
   * Shows a point of a leg.
   *
   * @param point the point
   * @return the object, or a gap when none stands there that the member may see; the gap of a
   *     terminal or gateway carries its name
   */
  @NotNull
  TradeRouteLegPoint point(@NotNull PathPoint point) {
    return switch (point) {
      case PathPoint.MapObject(UUID id) -> {
        TradeMapLabel label = mapObjects.get(id);
        yield label == null
            ? TradeRouteLegPoint.GAP
            : new TradeRouteLegPoint(id, label.name(), label.nameDe());
      }
      case PathPoint.UnlinkedTerminal(UUID id) -> TradeRouteLegPoint.gap(terminal(id).name());
      case PathPoint.UnlinkedGateway(JumpConnection connection, UUID orbitId) -> {
        JumpGateway first = connection.first();
        JumpGateway end = first.orbitId().equals(orbitId) ? first : connection.second();
        yield TradeRouteLegPoint.gap(end.orbitName());
      }
    };
  }
}
