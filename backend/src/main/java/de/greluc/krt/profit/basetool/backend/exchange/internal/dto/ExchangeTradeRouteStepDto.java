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

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequestLimits;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeSide;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * What every edit step of a trade route may carry (REQ-TXCH-015, REQ-TXCH-016). A step on a base
 * sends only what changes; one without a base sends the request and the stops.
 */
public sealed interface ExchangeTradeRouteStepDto {

  /**
   * Names the route the step starts from.
   *
   * @return the base, or {@code null} without one
   */
  @Nullable
  ExchangeTradeRouteBaseDto base();

  /**
   * Returns the request that replaces the base's.
   *
   * @return the request, or {@code null} for the base's
   */
  @Nullable
  ExchangeTradeRouteRequestDto request();

  /**
   * Returns the whole stop sequence, a round trip without its return.
   *
   * @return the stops, or {@code null} for the base's
   */
  @Nullable
  List<ExchangeTradeStepStopDto> stops();

  /**
   * Returns every mark of the route.
   *
   * @return the marks, or {@code null} for the base's
   */
  @Nullable
  List<ExchangeTradeStepMarkDto> marks();

  /**
   * A route a job of the client found, or the route the member flies.
   *
   * @param jobId the job, or {@code null} for a flight
   * @param routeIndex the route's index in its result, or {@code null} for a flight
   * @param flightId the running flight, or {@code null} for a job
   * @param routeCounter the counter of the flight's route, or {@code null} for a job
   */
  record ExchangeTradeRouteBaseDto(
      @Nullable UUID jobId,
      @Nullable @Min(0) Integer routeIndex,
      @Nullable UUID flightId,
      @Nullable @Min(0) Long routeCounter) {

    /**
     * Whether exactly one route is named in full.
     *
     * @return {@code true} for a job with a route index or a flight with a route counter
     */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "A base names either a job's route or a flight and its route counter")
    public boolean isOneRoute() {
      return flightId == null
          ? jobId != null && routeIndex != null && routeCounter == null
          : jobId == null && routeIndex == null && routeCounter != null;
    }
  }

  /**
   * A stop of the sequence.
   *
   * @param terminal its terminal
   * @param pinned whether it keeps its position when the rest is optimised, or {@code null} for the
   *     base's state; a terminal new against the base is pinned
   */
  record ExchangeTradeStepStopDto(
      @NotNull @Valid ExchangeTradeRefDto terminal, @Nullable Boolean pinned) {}

  /**
   * What the member found at a terminal.
   *
   * @param terminal the terminal
   * @param commodity the commodity
   * @param side what the route does with it there
   * @param remainingScu what is left for all ships together, or {@code null} for nothing
   */
  record ExchangeTradeStepMarkDto(
      @NotNull @Valid ExchangeTradeRefDto terminal,
      @NotNull @Valid ExchangeTradeRefDto commodity,
      @NotNull TradeSide side,
      @Nullable @Min(0) Integer remainingScu) {}

  /**
   * An alternative the member takes at a stop.
   *
   * @param commodity the commodity
   * @param buyStop the index of the stop it is bought at
   * @param sellStop the index of the later stop it is sold at
   * @param scu how much all ships take together
   */
  record ExchangeTradeTakenDto(
      @NotNull @Valid ExchangeTradeRefDto commodity,
      @NotNull @Min(0) Integer buyStop,
      @NotNull @Min(1) Integer sellStop,
      @NotNull @Min(1) Integer scu) {}

  /** What happens to the cargo plan of the base. */
  enum PlanMode {
    /** It is planned anew. */
    REPLAN,

    /** It stays and is only checked again. */
    KEEP
  }

  /** What happens to the cargo bought before an appended stop. */
  enum PriorCargo {
    /** It stays for the later stops. */
    HOLD,

    /** It is planned anew. */
    REPLAN
  }

  /**
   * Plans the cargo of given stops.
   *
   * @param base the route it starts from
   * @param request the request that replaces the base's
   * @param stops the whole stop sequence
   * @param marks every mark of the route
   * @param mode what happens to the base's cargo plan, planned anew when left out
   * @param priorCargo what happens to the earlier cargo when the step appends one stop
   * @param taken the alternatives to add to the kept plan
   */
  record ExchangeTradeRouteReplanDto(
      @Nullable @Valid ExchangeTradeRouteBaseDto base,
      @Nullable @Valid ExchangeTradeRouteRequestDto request,
      @Nullable @Size(max = RouteRequestLimits.MAX_STOPS)
          List<@NotNull @Valid ExchangeTradeStepStopDto> stops,
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeStepMarkDto> marks,
      @Nullable PlanMode mode,
      @Nullable PriorCargo priorCargo,
      @Nullable @Size(min = 1, max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeTakenDto> taken)
      implements ExchangeTradeRouteStepDto {

    /**
     * Checks that the step asks for one thing at a time.
     *
     * @return {@code false} when it holds the earlier cargo and keeps the plan at once, or adds an
     *     alternative to a plan that is made anew
     */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "HOLD, KEEP and taken alternatives exclude each other")
    public boolean isOneMode() {
      boolean holds = priorCargo == PriorCargo.HOLD;
      return !(holds && (mode == PlanMode.KEEP || taken != null))
          && !(taken != null && mode == PlanMode.REPLAN);
    }
  }

  /**
   * Searches better stops around the pinned ones.
   *
   * @param base the route it starts from
   * @param request the request that replaces the base's
   * @param stops the whole stop sequence
   * @param marks every mark of the route
   */
  record ExchangeTradeRouteOptimiseDto(
      @NotNull @Valid ExchangeTradeRouteBaseDto base,
      @Nullable @Valid ExchangeTradeRouteRequestDto request,
      @Nullable @Size(max = RouteRequestLimits.MAX_STOPS)
          List<@NotNull @Valid ExchangeTradeStepStopDto> stops,
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeStepMarkDto> marks)
      implements ExchangeTradeRouteStepDto {}

  /**
   * Ranks the terminals for one more stop.
   *
   * @param base the route it starts from
   * @param request the request that replaces the base's
   * @param stops the whole stop sequence
   * @param marks every mark of the route
   * @param position the index the new stop would have
   * @param priorCargo what happens to the earlier cargo when the stop is appended
   * @param soldCommodity the commodity the stop has to buy, or {@code null} for any
   */
  record ExchangeTradeRouteCandidatesDto(
      @Nullable @Valid ExchangeTradeRouteBaseDto base,
      @Nullable @Valid ExchangeTradeRouteRequestDto request,
      @Nullable @Size(max = RouteRequestLimits.MAX_STOPS)
          List<@NotNull @Valid ExchangeTradeStepStopDto> stops,
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeStepMarkDto> marks,
      @NotNull @Min(0) Integer position,
      @Nullable PriorCargo priorCargo,
      @Nullable @Valid ExchangeTradeRefDto soldCommodity)
      implements ExchangeTradeRouteStepDto {}

  /**
   * Lists what else a stop can load.
   *
   * @param base the route it starts from
   * @param request the request that replaces the base's
   * @param stops the whole stop sequence
   * @param marks every mark of the route
   * @param stop the index of the stop to load at
   */
  record ExchangeTradeRouteAlternativesDto(
      @NotNull @Valid ExchangeTradeRouteBaseDto base,
      @Nullable @Valid ExchangeTradeRouteRequestDto request,
      @Nullable @Size(max = RouteRequestLimits.MAX_STOPS)
          List<@NotNull @Valid ExchangeTradeStepStopDto> stops,
      @Nullable @Size(max = DtoConstraints.MAX_LISTED)
          List<@NotNull @Valid ExchangeTradeStepMarkDto> marks,
      @NotNull @Min(0) Integer stop)
      implements ExchangeTradeRouteStepDto {}
}
