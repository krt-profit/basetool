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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueTradeKind;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRefDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteRequestDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteBaseDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteCandidatesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeRouteReplanDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeStepMarkDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeStepStopDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.ExchangeTradeTakenDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.PlanMode;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeRouteStepDto.PriorCargo;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteBase;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCandidatesRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCargoMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEdit;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteEditStop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteMark;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteReplanRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteTakenTrade;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.springframework.stereotype.Component;

/** Maps the edit steps of a client to those of the route tool (REQ-TXCH-015, REQ-TXCH-016). */
@Component
@RequiredArgsConstructor
class TradeRouteStepMapper {

  private final TradeRouteRequestMapper requests;

  /**
   * Maps what a step works on. The terminals an edit took off the route stay with the base.
   *
   * @param step the step
   * @param inherited the request the step takes over from its base, or {@code null} without one
   * @param references resolves its references
   * @param loadouts what the client may do with the member's loadouts
   * @return the edit
   */
  @NotNull
  RouteEdit edit(
      @NotNull ExchangeTradeRouteStepDto step,
      @Nullable RouteRequest inherited,
      @NotNull TradeRouteReferences references,
      @NotNull TradeRouteLoadoutAccess loadouts) {
    ExchangeTradeRouteBaseDto base = step.base();
    ExchangeTradeRouteRequestDto request = step.request();
    return new RouteEdit(
        base == null ? null : base(base),
        request == null ? inherited : requests.request(request, "/request", references, loadouts),
        stops(step.stops(), references),
        marks(step.marks(), references),
        null);
  }

  /**
   * Maps a base.
   *
   * @param base the base
   * @return the route it names
   */
  @NotNull
  static RouteBase base(@NotNull ExchangeTradeRouteBaseDto base) {
    return new RouteBase(base.jobId(), base.routeIndex(), base.flightId(), base.routeCounter());
  }

  /**
   * Maps a re-plan of the cargo.
   *
   * @param step the step
   * @param inherited the request of its base, or {@code null} without one
   * @param references resolves its references
   * @param loadouts what the client may do with the member's loadouts
   * @return the route tool's request
   */
  @NotNull
  RouteReplanRequest replan(
      @NotNull ExchangeTradeRouteReplanDto step,
      @Nullable RouteRequest inherited,
      @NotNull TradeRouteReferences references,
      @NotNull TradeRouteLoadoutAccess loadouts) {
    List<ExchangeTradeTakenDto> taken = Objects.requireNonNullElse(step.taken(), List.of());
    return new RouteReplanRequest(
        edit(step, inherited, references, loadouts),
        modeOf(step),
        IntStream.range(0, taken.size())
            .mapToObj(index -> {
              ExchangeTradeTakenDto trade = taken.get(index);
              return new RouteTakenTrade(
                  commodity(trade.commodity(), "/taken/" + index + "/commodity", references),
                  trade.buyStop(),
                  trade.sellStop(),
                  trade.scu());
            })
            .toList());
  }

  @NotNull
  private static RouteCargoMode modeOf(@NotNull ExchangeTradeRouteReplanDto step) {
    if (step.taken() != null) {
      return RouteCargoMode.ADD;
    }
    if (step.priorCargo() == PriorCargo.HOLD) {
      return RouteCargoMode.HOLD;
    }
    return step.mode() == PlanMode.KEEP ? RouteCargoMode.KEEP : RouteCargoMode.REPLAN;
  }

  /**
   * Maps the choice of a further stop.
   *
   * @param step the step
   * @param inherited the request of its base, or {@code null} without one
   * @param references resolves its references
   * @param loadouts what the client may do with the member's loadouts
   * @return the route tool's request
   */
  @NotNull
  RouteCandidatesRequest candidates(
      @NotNull ExchangeTradeRouteCandidatesDto step,
      @Nullable RouteRequest inherited,
      @NotNull TradeRouteReferences references,
      @NotNull TradeRouteLoadoutAccess loadouts) {
    ExchangeTradeRefDto sold = step.soldCommodity();
    return new RouteCandidatesRequest(
        edit(step, inherited, references, loadouts),
        step.position(),
        step.priorCargo() == PriorCargo.HOLD,
        sold == null ? null : commodity(sold, "/soldCommodity", references));
  }

  @Nullable
  @Unmodifiable
  private static List<RouteEditStop> stops(
      @Nullable List<ExchangeTradeStepStopDto> stops, @NotNull TradeRouteReferences references) {
    return stops == null
        ? null
        : IntStream.range(0, stops.size())
            .mapToObj(index -> {
              ExchangeTradeStepStopDto stop = stops.get(index);
              return new RouteEditStop(
                  terminal(stop.terminal(), "/stops/" + index + "/terminal", references),
                  stop.pinned());
            })
            .toList();
  }

  @Nullable
  @Unmodifiable
  static List<RouteMark> marks(
      @Nullable List<ExchangeTradeStepMarkDto> marks, @NotNull TradeRouteReferences references) {
    return marks == null
        ? null
        : IntStream.range(0, marks.size())
            .mapToObj(index -> {
              ExchangeTradeStepMarkDto mark = marks.get(index);
              String at = "/marks/" + index;
              return new RouteMark(
                  terminal(mark.terminal(), at + "/terminal", references),
                  commodity(mark.commodity(), at + "/commodity", references),
                  mark.side(),
                  Objects.requireNonNullElse(mark.remainingScu(), 0));
            })
            .toList();
  }

  @NotNull
  private static UUID terminal(
      @NotNull ExchangeTradeRefDto reference,
      @NotNull String pointer,
      @NotNull TradeRouteReferences references) {
    return references.idOf(CatalogueTradeKind.TERMINAL, pointer, reference);
  }

  @NotNull
  private static UUID commodity(
      @NotNull ExchangeTradeRefDto reference,
      @NotNull String pointer,
      @NotNull TradeRouteReferences references) {
    return references.idOf(CatalogueTradeKind.COMMODITY, pointer, reference);
  }
}
