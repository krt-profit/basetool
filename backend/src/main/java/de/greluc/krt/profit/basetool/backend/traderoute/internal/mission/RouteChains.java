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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.mission;

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteShipDrive;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteContent;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.RouteChain.Link;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.mission.RouteChain.Transfer;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelConditions;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelGeometry;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelLeg;
import de.greluc.krt.profit.basetool.backend.travel.api.TravelPlace;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** Joins the routes each unit flies in turn. Nothing is optimised (REQ-TRADE-103). */
final class RouteChains {

  private RouteChains() {}

  /**
   * Builds the chain of every unit that is in a fleet.
   *
   * @param routes the mission's routes in their order
   * @param geometry what the transfer flights are computed on
   * @return the chains, in the order the units first fly
   */
  @NotNull
  @Unmodifiable
  static List<RouteChain> of(@NotNull List<MissionRoute> routes, @NotNull TravelGeometry geometry) {
    Map<UUID, List<Part>> parts = new LinkedHashMap<>();
    for (MissionRoute route : routes) {
      List<FleetMember> fleet = route.getFleet();
      for (int ship = 0; ship < fleet.size(); ship++) {
        parts
            .computeIfAbsent(fleet.get(ship).unitId(), _ -> new ArrayList<>())
            .add(new Part(route, ship));
      }
    }
    return parts.entrySet().stream()
        .map(entry -> chain(entry.getKey(), entry.getValue(), geometry))
        .toList();
  }

  @NotNull
  private static RouteChain chain(
      @NotNull UUID unitId, @NotNull List<Part> parts, @NotNull TravelGeometry geometry) {
    List<Transfer> transfers = new ArrayList<>();
    for (int next = 1; next < parts.size(); next++) {
      transfers.add(transfer(parts.get(next - 1), parts.get(next), geometry));
    }
    return new RouteChain(
        unitId,
        parts.stream()
            .map(part -> new Link(Objects.requireNonNull(part.route().getId()), part.ship()))
            .toList(),
        transfers,
        sum(
            Stream.concat(
                    parts.stream().map(part -> part.content().getSeconds()),
                    transfers.stream().map(Transfer::seconds))
                .toList()));
  }

  @Nullable
  private static Double sum(@NotNull List<@Nullable Double> seconds) {
    double total = 0;
    for (Double part : seconds) {
      if (part == null) {
        return null;
      }
      total += part;
    }
    return total;
  }

  /** The flight obeys what the route it leads to avoids. */
  @NotNull
  private static Transfer transfer(
      @NotNull Part from, @NotNull Part to, @NotNull TravelGeometry geometry) {
    TradeRouteStop start = from.content().getRoute().stops().getLast();
    TradeRouteStop end = to.content().getRoute().stops().getFirst();
    TravelLeg leg =
        geometry.leg(
            new TravelPlace.Terminal(start.terminalId()),
            new TravelPlace.Terminal(end.terminalId()),
            TravelConditions.with(to.drives())
                .withAvoided(to.content().getRequest().avoided().in(geometry.systemGraph())));
    return switch (leg) {
      case TravelLeg.Known known ->
          new Transfer(start.terminalName(), end.terminalName(), known.seconds(), known.metres());
      case TravelLeg.Unknown _, TravelLeg.Unreachable _ ->
          new Transfer(start.terminalName(), end.terminalName(), null, null);
    };
  }

  /**
   * A unit's part in one route.
   *
   * @param route the route
   * @param ship the position of the unit's ship in the plan
   */
  private record Part(@NotNull MissionRoute route, int ship) {

    @NotNull
    private RouteContent content() {
      return route.getContent();
    }

    @NotNull
    private List<QuantumDrive> drives() {
      RouteShipDrive drive = content().getShips().get(ship).values().drive();
      return drive == null ? List.of() : List.of(drive.values());
    }
  }
}
