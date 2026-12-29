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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.traderoute.api.KindMinutes;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MonitoringFilter;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteLoadoutKind;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteObjective;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.technical.ExactIntegerDeserializer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * What a client asks a trade route for (REQ-TXCH-012). A member left out has the value of a fresh
 * form.
 *
 * @param ships the ships that fly
 * @param maxStops the most stops
 * @param roundTrip whether the route returns to its first stop
 * @param startTerminal where it starts
 * @param endTerminal where it ends
 * @param objective what it is best at
 * @param timeLimitMinutes the time limit of the highest profit
 * @param minimumProfit the profit the fastest route needs
 * @param places the filters on places
 * @param forcedTerminals the terminals it must visit
 * @param excludedTerminals the terminals it must not visit
 * @param commodities the filters on commodities
 * @param offers the filters on offers
 * @param avoided the travel it avoids
 * @param plannedRuns how often it is to be flown
 * @param stopTimes the minutes a stop costs, or {@code null} for the member's own
 * @param safetyMarginPercent how much dearer purchases and cheaper sales are planned, in percent
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExchangeTradeRouteRequestDto(
    @NotEmpty @Size(max = RouteRequestLimits.MAX_SHIPS)
        List<@NotNull @Valid ExchangeTradeShipEntryDto> ships,
    @Nullable Integer maxStops,
    @Nullable Boolean roundTrip,
    @Nullable @Valid ExchangeTradeRefDto startTerminal,
    @Nullable @Valid ExchangeTradeRefDto endTerminal,
    @Nullable RouteObjective objective,
    @Nullable Integer timeLimitMinutes,
    @Nullable Long minimumProfit,
    @Nullable @Valid ExchangeTradePlaceFiltersDto places,
    @Nullable @Size(max = DtoConstraints.MAX_LISTED)
        List<@NotNull @Valid ExchangeTradeRefDto> forcedTerminals,
    @Nullable @Size(max = DtoConstraints.MAX_LISTED)
        List<@NotNull @Valid ExchangeTradeRefDto> excludedTerminals,
    @Nullable @Valid ExchangeTradeCommodityFiltersDto commodities,
    @Nullable @Valid ExchangeTradeOfferFiltersDto offers,
    @Nullable @Valid ExchangeTradeAvoidancesDto avoided,
    @Nullable Integer plannedRuns,
    @Nullable @Valid ExchangeTradeStopTimesDto stopTimes,
    @Nullable @JsonDeserialize(using = ExactIntegerDeserializer.class)
        Integer safetyMarginPercent) {

  /**
   * The minutes to compute with instead of the member's own. What is left out has the default.
   *
   * @param stopOverheads the minutes per stop
   * @param convoySurcharges the minutes per further ship of a convoy
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeStopTimesDto(
      @Nullable @Valid ExchangeTradeKindMinutesDto stopOverheads,
      @Nullable @Valid ExchangeTradeKindMinutesDto convoySurcharges) {}

  /**
   * Minutes by the kind of place a stop is at.
   *
   * @param spaceStation at a space station
   * @param city in a city
   * @param outpost at an outpost
   * @param other at any other place
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeKindMinutesDto(
      @Nullable @Min(0) @Max(KindMinutes.MAX) Integer spaceStation,
      @Nullable @Min(0) @Max(KindMinutes.MAX) Integer city,
      @Nullable @Min(0) @Max(KindMinutes.MAX) Integer outpost,
      @Nullable @Min(0) @Max(KindMinutes.MAX) Integer other) {}

  /**
   * Ships of one type, or one hangar ship.
   *
   * @param shipType the ship type, absent for a hangar ship
   * @param count how many of the type fly
   * @param hangarShip the exchange id of the member's ship, absent for a type
   * @param quantumDrive another quantum drive than its own
   * @param reservedScu the hold kept free, in SCU
   * @param startingCapital the money it starts with
   * @param loadout which loadout of the hangar ship counts
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeShipEntryDto(
      @Nullable @Valid ExchangeTradeRefDto shipType,
      @Nullable Integer count,
      @Nullable UUID hangarShip,
      @Nullable @Valid ExchangeTradeRefDto quantumDrive,
      @Nullable Integer reservedScu,
      @Nullable Long startingCapital,
      @Nullable @Valid ExchangeTradeShipLoadoutDto loadout) {}

  /**
   * The loadout a hangar ship counts with.
   *
   * @param kind which one
   * @param loadoutId the stored loadout, only for {@link RouteLoadoutKind#STORED}
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeShipLoadoutDto(
      @jakarta.validation.constraints.NotNull RouteLoadoutKind kind, @Nullable UUID loadoutId) {}

  /**
   * The filters on the places of a route.
   *
   * @param starSystems the star systems to stay in, all when empty
   * @param locationKinds the kinds of place, all when left out
   * @param loadingModes the ways to load cargo, all when left out
   * @param refuellingOnly whether every stop offers fuel
   * @param armisticeOnly whether every stop lies in an armistice zone
   * @param monitoring whether stops are monitored
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradePlaceFiltersDto(
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeRefDto> starSystems,
      @Nullable @Size(min = 1) List<@NotNull LocationKind> locationKinds,
      @Nullable @Size(min = 1) List<@NotNull LoadingMode> loadingModes,
      @Nullable Boolean refuellingOnly,
      @Nullable Boolean armisticeOnly,
      @Nullable MonitoringFilter monitoring) {}

  /**
   * The filters on the commodities of a route.
   *
   * @param categories the categories to trade, all when empty
   * @param included the only commodities to trade, all when empty
   * @param excluded the commodities not to trade
   * @param illegalAllowed whether illegal ones may be traded
   * @param warningAllowed whether ones with a warning may be traded
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeCommodityFiltersDto(
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeRefDto> categories,
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeRefDto> included,
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeRefDto> excluded,
      @Nullable Boolean illegalAllowed,
      @Nullable Boolean warningAllowed) {}

  /**
   * The filters on what is offered at a stop.
   *
   * @param probablyAvailableOnly whether only probably available offers count
   * @param maxDanger the highest mean danger
   * @param maxBugs the highest mean of the bug rating
   * @param minAvailabilityPercent the lowest reliability
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeOfferFiltersDto(
      @Nullable Boolean probablyAvailableOnly,
      @Nullable BigDecimal maxDanger,
      @Nullable BigDecimal maxBugs,
      @Nullable Integer minAvailabilityPercent) {}

  /**
   * The travel a route avoids.
   *
   * @param connections the jump connections
   * @param starSystems the star systems
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  public record ExchangeTradeAvoidancesDto(
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeConnectionDto> connections,
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeRefDto> starSystems) {}

  /**
   * A jump connection by the two star systems it joins.
   *
   * @param systems the two systems, in any order
   */
  public record ExchangeTradeConnectionDto(
      @jakarta.validation.constraints.NotNull @Size(min = 2, max = 2)
          List<@NotNull @Valid ExchangeTradeRefDto> systems) {}
}
