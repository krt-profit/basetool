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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.catalogue.model.TradingCategoryDto;
import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code RouteChoicesResponse}: what a route request can name, and
 * the limits it keeps to. It is the same for every member.
 *
 * @param dataVersion the version of the route data the choices come from
 * @param limits the limits
 * @param starSystems the star systems, by name
 * @param connections the jump connections, by the names of their systems
 * @param categories the commodity groups, each followed by its subgroups
 * @param terminals the terminals, by name
 * @param commodities the commodities, by name
 */
@DtoMirror
public record RouteChoicesResponse(
    String dataVersion,
    Limits limits,
    List<StarSystemChoice> starSystems,
    List<ConnectionChoice> connections,
    List<TradingCategoryDto> categories,
    List<TerminalChoice> terminals,
    List<CommodityChoice> commodities) {

  /**
   * The limits of requests and routes.
   *
   * @param searchStops the most stops a search plans
   * @param shortSearchStops the most stops of a short search
   * @param routeStops the most stops any route holds
   * @param timeLimitMinutes the longest time limit of a request
   * @param ships the most ships of a request
   * @param savedRoutes the most routes a member keeps
   * @param historySteps how many edit steps a tab of the planner keeps
   * @param deadlineSeconds how long a computation may take
   * @param means the limits a request may set on the mean danger and bug rating
   * @param availabilities the limits it may set on the availability in percent
   */
  public record Limits(
      int searchStops,
      int shortSearchStops,
      int routeStops,
      int timeLimitMinutes,
      int ships,
      int savedRoutes,
      int historySteps,
      long deadlineSeconds,
      RatingLimits means,
      RatingLimits availabilities) {}

  /**
   * The limits a request may set on a rating.
   *
   * @param least the lowest one
   * @param most the highest one
   * @param step how far apart they are
   */
  public record RatingLimits(BigDecimal least, BigDecimal most, BigDecimal step) {}

  /**
   * A star system.
   *
   * @param id its id
   * @param name its name
   */
  public record StarSystemChoice(UUID id, String name) {}

  /**
   * A jump connection a member can avoid.
   *
   * @param gatewayOrbitId the gateway at one end
   * @param starSystemName the star system there
   * @param otherGatewayOrbitId the gateway at the other end
   * @param otherStarSystemName the star system there
   */
  public record ConnectionChoice(
      UUID gatewayOrbitId,
      String starSystemName,
      UUID otherGatewayOrbitId,
      String otherStarSystemName) {}

  /**
   * A commodity terminal.
   *
   * @param id its id
   * @param name its name
   * @param placeId the starmap object of its place, or {@code null}
   * @param placeName its space station, city or outpost, or {@code null}
   * @param bodyName its moon or planet, or {@code null}
   * @param starSystemId its star system, or {@code null}
   * @param starSystemName that system's name, or {@code null}
   * @param locationKind the kind of its place
   * @param loadingModes how cargo is loaded there
   * @param refuelling whether ships refuel there
   * @param armistice whether its place is an armistice zone, or {@code null} when nobody knows
   * @param monitored whether its place is monitored, or {@code null} when nobody knows
   * @param danger how dangerous members find its place, or {@code null} without a report
   * @param bugs how buggy members find it, or {@code null} without a report
   */
  public record TerminalChoice(
      UUID id,
      String name,
      UUID placeId,
      String placeName,
      String bodyName,
      UUID starSystemId,
      String starSystemName,
      @BackendEnumAsString String locationKind,
      Set<String> loadingModes,
      boolean refuelling,
      Boolean armistice,
      Boolean monitored,
      RatingAggregate danger,
      RatingAggregate bugs) {}

  /**
   * A commodity.
   *
   * @param id its id
   * @param name its name
   * @param illegal whether trading it is illegal
   * @param warnings why it needs care
   */
  public record CommodityChoice(UUID id, String name, boolean illegal, Set<String> warnings) {}
}
