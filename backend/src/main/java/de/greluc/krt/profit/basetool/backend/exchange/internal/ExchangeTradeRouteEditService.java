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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteJobDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteAlternativesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteBaseDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteCandidatesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteOptimiseDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteReplanDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteAlternativesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJob;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteJobChannel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteOptimiseRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RoutePlanning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/**
 * Runs the edit steps of a client as route jobs (REQ-TXCH-015, REQ-TXCH-016). A step names its base
 * and what changes, never a cargo plan.
 */
@Service
@RequiredArgsConstructor
public class ExchangeTradeRouteEditService {

  private final ExchangeGate gate;
  private final RoutePlanning planning;
  private final TradeRouteHoldings holdings;
  private final TradeRouteLoadouts loadouts;
  private final TradeRouteRequestMapper requests;
  private final TradeRouteStepMapper steps;
  private final TradeRouteReferenceReader references;
  private final TradeRouteJobAnswers answers;

  /**
   * Plans the cargo of given stops.
   *
   * @param step the step
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job
   */
  @NotNull
  public ExchangeTradeRouteJobDto replan(
      @NotNull ExchangeTradeRouteReplanDto step,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    TradeRouteLoadoutAccess access = loadouts.of(authentication);
    RouteRequest inherited = inherited(step, caller, authentication, access);
    return started(
        caller,
        access,
        references.resolve(known -> steps.replan(step, inherited, known, access)),
        planning::replan);
  }

  /**
   * Searches better stops around the pinned ones.
   *
   * @param step the step
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job
   */
  @NotNull
  public ExchangeTradeRouteJobDto optimise(
      @NotNull ExchangeTradeRouteOptimiseDto step,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    TradeRouteLoadoutAccess access = loadouts.of(authentication);
    RouteRequest inherited = inherited(step, caller, authentication, access);
    return started(
        caller,
        access,
        references.resolve(
            known -> new RouteOptimiseRequest(steps.edit(step, inherited, known, access))),
        planning::optimise);
  }

  /**
   * Ranks the terminals for one more stop.
   *
   * @param step the step
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job
   */
  @NotNull
  public ExchangeTradeRouteJobDto candidates(
      @NotNull ExchangeTradeRouteCandidatesDto step,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    TradeRouteLoadoutAccess access = loadouts.of(authentication);
    RouteRequest inherited = inherited(step, caller, authentication, access);
    return started(
        caller,
        access,
        references.resolve(known -> steps.candidates(step, inherited, known, access)),
        planning::candidates);
  }

  /**
   * Lists what else a stop can load.
   *
   * @param step the step
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @return the job
   */
  @NotNull
  public ExchangeTradeRouteJobDto alternatives(
      @NotNull ExchangeTradeRouteAlternativesDto step,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    TradeRouteLoadoutAccess access = loadouts.of(authentication);
    RouteRequest inherited = inherited(step, caller, authentication, access);
    return started(
        caller,
        access,
        references.resolve(known ->
            new RouteAlternativesRequest(steps.edit(step, inherited, known, access), step.stop())),
        planning::alternatives);
  }

  /**
   * Checks the base of a step, whose figures come back beside the new ones, and finds the request
   * the step takes over from it. A flight keeps its own, frozen one.
   *
   * @param step the step
   * @param caller the acting member and client
   * @param authentication the same caller with its capabilities
   * @param access what the client may do with the member's loadouts
   * @return the base's request, or {@code null} when the step brings one or has no base
   */
  @Nullable
  private RouteRequest inherited(
      @NotNull ExchangeTradeRouteStepDto step,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication,
      @NotNull TradeRouteLoadoutAccess access) {
    ExchangeTradeRouteBaseDto base = step.base();
    RouteRequest taken = base == null ? null : requestOf(base, caller, authentication);
    ExchangeTradeRouteRequestDto own = step.request();
    if (own != null) {
      requests.requireShips(own.ships(), authentication);
      return null;
    }
    return taken == null ? null : access.inherited(taken);
  }

  @Nullable
  private RouteRequest requestOf(
      @NotNull ExchangeTradeRouteBaseDto base,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    if (base.flightId() == null) {
      return holdings.requestOf(TradeRouteStepMapper.base(base), caller, authentication);
    }
    requireEditable(base, caller, authentication);
    return null;
  }

  /** A flight is edited by who may fly it, on the route the client sees. */
  private void requireEditable(
      @NotNull ExchangeTradeRouteBaseDto base,
      @NotNull ExchangeCaller caller,
      @NotNull Authentication authentication) {
    gate.requireFurther(ExchangeCapability.TRADE_ROUTES_FLY, authentication);
    MemberFlight flight = holdings.flight(caller, authentication).flight();
    if (!flight.id().equals(base.flightId())
        || !Objects.equals(flight.routeCounter(), base.routeCounter())) {
      throw new TradeRouteProblemException(
          TradeRouteProblemCode.TRADE_ROUTE_BASE_NOT_USABLE, "error.traderoute.flight.moved");
    }
  }

  @NotNull
  private <T> ExchangeTradeRouteJobDto started(
      @NotNull ExchangeCaller caller,
      @NotNull TradeRouteLoadoutAccess access,
      @NotNull TradeRouteReferenceReader.Resolved<T> request,
      @NotNull Start<T> start) {
    return answers.job(
        request.calling(
            () -> start.with(caller.member(), TradeRouteChannel.of(caller), request.value())),
        access);
  }

  /**
   * Starts a job of one kind.
   *
   * @param <T> the request of the kind
   */
  @FunctionalInterface
  private interface Start<T> {

    /**
     * Starts the job.
     *
     * @param memberId the member it belongs to
     * @param channel the channel it belongs to
     * @param request what it computes
     * @return the job
     */
    @NotNull
    RouteJob with(@NotNull UUID memberId, @NotNull RouteJobChannel channel, @NotNull T request);
  }
}
