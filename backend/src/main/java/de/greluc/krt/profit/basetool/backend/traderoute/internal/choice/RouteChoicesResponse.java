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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.choice;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradingCategoryDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RatingAggregate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a route request can name, and the limits it keeps to. It is the same for every member.
 *
 * @param dataVersion the version of the route data the choices come from
 * @param limits the limits
 * @param starSystems the star systems, by name
 * @param connections the jump connections, by the names of their systems
 * @param categories the commodity groups, each followed by its subgroups
 * @param terminals the terminals, by name
 * @param commodities the commodities, by name
 */
public record RouteChoicesResponse(
    @NotNull String dataVersion,
    @NotNull Limits limits,
    @NotNull @Unmodifiable List<@NotNull StarSystemChoice> starSystems,
    @NotNull @Unmodifiable List<@NotNull ConnectionChoice> connections,
    @NotNull @Unmodifiable List<@NotNull TradingCategoryDto> categories,
    @With @NotNull @Unmodifiable List<@NotNull TerminalChoice> terminals,
    @NotNull @Unmodifiable List<@NotNull CommodityChoice> commodities) {

  /** Copies the lists. */
  public RouteChoicesResponse {
    starSystems = List.copyOf(starSystems);
    connections = List.copyOf(connections);
    categories = List.copyOf(categories);
    terminals = List.copyOf(terminals);
    commodities = List.copyOf(commodities);
  }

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
      @NotNull RatingLimits means,
      @NotNull RatingLimits availabilities) {}

  /**
   * The limits a request may set on a rating.
   *
   * @param least the lowest one
   * @param most the highest one
   * @param step how far apart they are
   */
  public record RatingLimits(
      @NotNull BigDecimal least, @NotNull BigDecimal most, @NotNull BigDecimal step) {}

  /**
   * A star system.
   *
   * @param id its id
   * @param name its name
   */
  public record StarSystemChoice(@NotNull UUID id, @NotNull String name) {}

  /**
   * A jump connection a member can avoid.
   *
   * @param gatewayOrbitId the gateway at one end
   * @param starSystemName the star system there
   * @param otherGatewayOrbitId the gateway at the other end
   * @param otherStarSystemName the star system there
   */
  public record ConnectionChoice(
      @NotNull UUID gatewayOrbitId,
      @NotNull String starSystemName,
      @NotNull UUID otherGatewayOrbitId,
      @NotNull String otherStarSystemName) {}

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
   * @param danger how dangerous members find its place, or {@code null} with too few reports
   * @param bugs how buggy members find it, or {@code null} with too few reports
   */
  public record TerminalChoice(
      @NotNull UUID id,
      @NotNull String name,
      @Nullable UUID placeId,
      @Nullable String placeName,
      @Nullable String bodyName,
      @Nullable UUID starSystemId,
      @Nullable String starSystemName,
      @NotNull LocationKind locationKind,
      @NotNull @Unmodifiable Set<@NotNull LoadingMode> loadingModes,
      boolean refuelling,
      @Nullable Boolean armistice,
      @Nullable Boolean monitored,
      @With @Nullable RatingAggregate danger,
      @With @Nullable RatingAggregate bugs) {

    /** Copies the loading modes. */
    public TerminalChoice {
      loadingModes = Set.copyOf(loadingModes);
    }
  }

  /**
   * A commodity.
   *
   * @param id its id
   * @param name its name
   * @param illegal whether trading it is illegal
   * @param warnings why it needs care
   */
  public record CommodityChoice(
      @NotNull UUID id,
      @NotNull String name,
      boolean illegal,
      @NotNull @Unmodifiable Set<@NotNull CommodityWarning> warnings) {

    /** Copies the warnings. */
    public CommodityChoice {
      warnings = Set.copyOf(warnings);
    }
  }
}
