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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.kernel.RequestSets;
import de.greluc.krt.profit.basetool.backend.travel.api.RouteAvoidances;
import de.greluc.krt.profit.basetool.technical.ExactIntegerDeserializer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.With;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * A request for a trade route (REQ-TRADE-017, REQ-TRADE-020 to REQ-TRADE-026). Only the ship list
 * is required; every other value left out is a fresh form's (REQ-TRADE-027).
 *
 * @param ships the ships that fly, one to ten in all
 * @param maxStops the most stops of the route, or {@code null} for a fresh form's
 * @param roundTrip whether the route ends at its first stop
 * @param startTerminalId the first stop, or {@code null} for the engine's choice
 * @param endTerminalId the last stop, or {@code null} for the engine's choice
 * @param objective what the search optimises; left out it is profit per hour, or maximum profit
 *     while a ship has no known drive
 * @param timeLimitMinutes the longest duration, only for maximum profit
 * @param minimumProfit the least profit in aUEC, only for fastest and required there
 * @param places where stops may lie
 * @param forcedTerminalIds the terminals that must be stops, whatever the place filters
 * @param excludedTerminalIds the terminals that are never stops, whatever the other settings
 * @param commodities which commodities may be traded
 * @param offers how good data and ratings must be
 * @param avoided the jump connections and star systems the route must not take
 * @param plannedRuns how often the route is to be flown on today's stock, once when left out
 * @param stopTimes the stop times to compute with, or {@code null} for the member's own
 * @param safetyMarginPercent how much dearer purchases and cheaper sales are planned, in percent of
 *     the expected price (REQ-TRADE-200)
 */
public record RouteRequest(
    @With @NotNull @NotEmpty @Size(max = RouteRequestLimits.MAX_SHIPS)
        List<@NotNull @Valid RouteShipEntry> ships,
    @With @Nullable @Min(RouteRequestLimits.MIN_STOPS) @Max(RouteRequestLimits.MAX_STOPS)
        Integer maxStops,
    boolean roundTrip,
    @With @Nullable UUID startTerminalId,
    @With @Nullable UUID endTerminalId,
    @With @Nullable RouteObjective objective,
    @Nullable @Min(1) @Max(RouteRequestLimits.MAX_TIME_LIMIT_MINUTES) Integer timeLimitMinutes,
    @Nullable @Min(1) @Max(RouteRequestLimits.MAX_AUEC) Long minimumProfit,
    @Valid RoutePlaceFilters places,
    @With @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> forcedTerminalIds,
    @With @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED)
        Set<@NotNull UUID> excludedTerminalIds,
    @With @Valid RouteCommodityFilters commodities,
    @Valid RouteOfferFilters offers,
    @With @Valid RouteAvoidances avoided,
    @With @Min(1) @Max(RouteRequestLimits.MAX_RUNS) Integer plannedRuns,
    @With @Nullable @Valid RouteStopTimes stopTimes,
    @With
        @Min(0)
        @Max(RouteRequestLimits.MAX_SAFETY_MARGIN_PERCENT)
        @JsonDeserialize(using = ExactIntegerDeserializer.class)
        Integer safetyMarginPercent) {

  /** Copies the lists and fills in what the request leaves out. */
  public RouteRequest {
    places = places == null ? RoutePlaceFilters.DEFAULT : places;
    forcedTerminalIds = RequestSets.copyOr(forcedTerminalIds, Set.of());
    excludedTerminalIds = RequestSets.copyOr(excludedTerminalIds, Set.of());
    commodities = commodities == null ? RouteCommodityFilters.DEFAULT : commodities;
    offers = offers == null ? RouteOfferFilters.DEFAULT : offers;
    avoided = avoided == null ? RouteAvoidances.DEFAULT : avoided;
    plannedRuns = plannedRuns == null ? 1 : plannedRuns;
    safetyMarginPercent =
        safetyMarginPercent == null
            ? RouteRequestLimits.DEFAULT_SAFETY_MARGIN_PERCENT
            : safetyMarginPercent;
  }

  /**
   * Makes a fresh form's request.
   *
   * @param ships the ships that fly
   * @return the request with every default
   */
  @NotNull
  public static RouteRequest fresh(@NotNull List<RouteShipEntry> ships) {
    return new RouteRequest(
        ships,
        null,
        false,
        null,
        null,
        null,
        null,
        null,
        RoutePlaceFilters.DEFAULT,
        Set.of(),
        Set.of(),
        RouteCommodityFilters.DEFAULT,
        RouteOfferFilters.DEFAULT,
        RouteAvoidances.DEFAULT,
        1,
        null,
        RouteRequestLimits.DEFAULT_SAFETY_MARGIN_PERCENT);
  }

  /**
   * Names the entry of each ship that flies.
   *
   * @return as many entries as ships, in their order
   */
  @NotNull
  @Unmodifiable
  public List<RouteShipEntry> entryPerShip() {
    return ships.stream()
        .flatMap(entry -> Collections.nCopies(entry.ships(), entry).stream())
        .toList();
  }

  /**
   * Whether all entries together stand for at most ten ships.
   *
   * @return {@code true} when they do; an absent list is refused on its own
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A request carries at most ten ships")
  public boolean isShipCountWithinLimit() {
    return ships == null
        || ships.stream().filter(Objects::nonNull).mapToInt(RouteShipEntry::ships).sum()
            <= RouteRequestLimits.MAX_SHIPS;
  }

  /**
   * Whether each hangar ship flies once.
   *
   * @return {@code true} when no two entries name the same hangar ship
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A hangar ship flies only once")
  public boolean isEachHangarShipOnce() {
    if (ships == null) {
      return true;
    }
    Set<UUID> named = new HashSet<>();
    return ships.stream()
        .filter(Objects::nonNull)
        .flatMap(ship -> Stream.ofNullable(ship.hangarShipId()))
        .allMatch(named::add);
  }

  /**
   * Whether the route's ends agree: a round trip ends at its start, any other route elsewhere.
   *
   * @return {@code true} when a round trip names no end and no other route ends where it starts
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(message = "A round trip takes no end terminal; any other route ends elsewhere")
  public boolean isEndConsistent() {
    return endTerminalId == null || (!roundTrip && !endTerminalId.equals(startTerminalId));
  }

  /**
   * Whether the objective has the bound it needs and none it does not know.
   *
   * @return {@code true} when a time limit comes with maximum profit only, and a minimum profit
   *     with fastest and only there
   */
  @JsonIgnore
  @Schema(hidden = true)
  @AssertTrue(
      message = "Fastest needs a minimum profit, and only maximum profit takes a time limit")
  public boolean isObjectiveBounded() {
    return switch (objective == null ? RouteObjective.PROFIT_PER_HOUR : objective) {
      case MAX_PROFIT -> minimumProfit == null;
      case PROFIT_PER_HOUR -> minimumProfit == null && timeLimitMinutes == null;
      case FASTEST -> minimumProfit != null && timeLimitMinutes == null;
    };
  }
}
