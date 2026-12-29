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

import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeAlternativeDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeCandidatesDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeCandidatesDto.ExchangeTradeCandidateDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeCandidatesDto.ExchangeTradeOnwardCargoDto;
import de.greluc.krt.profit.basetool.backend.exchange.internal.dto.ExchangeTradeCandidatesDto.ExchangeTradeOnwardDto;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteAlternative;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteOnwardHop;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/** Maps what a member can choose from while editing to the exchange's form (REQ-TXCH-016). */
final class TradeRouteChoiceMapper {

  /** The most alternatives an answer holds. */
  private static final int MAX_ALTERNATIVES = 1000;

  private final TradeRouteNames names;
  private final TradeRouteMapper routes;

  /**
   * Creates the mapper of one answer.
   *
   * @param names the names the answer uses
   */
  TradeRouteChoiceMapper(@NotNull TradeRouteNames names) {
    this.names = names;
    routes = new TradeRouteMapper(names);
  }

  /**
   * Maps the terminals for one more stop.
   *
   * @param found the terminals
   * @return the terminals for a client
   */
  @NotNull
  ExchangeTradeCandidatesDto candidates(@NotNull TradeRouteCandidates found) {
    TradeRouteFigures now = found.now();
    List<TradeRouteCandidate> onward = found.withOnwardFlight();
    return new ExchangeTradeCandidatesDto(
        now == null ? null : TradeRouteMapper.figures(now),
        ranking(found.upToHere()),
        onward == null ? null : ranking(onward),
        ranking(found.forced()));
  }

  @NotNull
  @Unmodifiable
  private List<ExchangeTradeCandidateDto> ranking(@NotNull List<TradeRouteCandidate> ranking) {
    return ranking.stream().map(this::candidate).toList();
  }

  @NotNull
  private ExchangeTradeCandidateDto candidate(@NotNull TradeRouteCandidate candidate) {
    TradeRouteOnwardHop onward = candidate.onward();
    return new ExchangeTradeCandidateDto(
        routes.stop(candidate.stop()),
        candidate.rank(),
        TradeRouteMapper.figures(candidate.figures()),
        candidate.overTimeLimit(),
        candidate.reachesMinimumProfit(),
        onward == null ? null : onward(onward),
        routes.lines(candidate.movedSales()),
        routes.lines(candidate.addedPurchases()),
        candidate.changedLines());
  }

  @NotNull
  private ExchangeTradeOnwardDto onward(@NotNull TradeRouteOnwardHop hop) {
    return new ExchangeTradeOnwardDto(
        names.terminal(hop.terminalId(), hop.terminalName()),
        hop.cargo().stream()
            .map(cargo ->
                new ExchangeTradeOnwardCargoDto(
                    names.commodity(cargo.commodityId(), cargo.commodityName()), cargo.scu()))
            .toList(),
        TradeRouteMapper.auec(hop.profit()),
        TradeRouteMapper.auec(hop.cautiousProfit()),
        TradeRouteMapper.secondsOrNull(hop.seconds()),
        true);
  }

  /**
   * Maps what else a stop can load.
   *
   * @param found the alternatives, the one that adds most first
   * @return the first {@value #MAX_ALTERNATIVES} of them for a client
   */
  @NotNull
  @Unmodifiable
  List<ExchangeTradeAlternativeDto> alternatives(@NotNull List<TradeRouteAlternative> found) {
    return found.stream()
        .limit(MAX_ALTERNATIVES)
        .map(alternative ->
            new ExchangeTradeAlternativeDto(
                names.commodity(alternative.commodityId(), alternative.commodityName()),
                alternative.buyStop(),
                alternative.sellStop(),
                names.terminal(alternative.sellTerminalId(), alternative.sellTerminalName()),
                alternative.scu(),
                TradeRouteMapper.auec(alternative.purchasePrice()),
                TradeRouteMapper.auec(alternative.salePrice()),
                TradeRouteMapper.auec(alternative.cautiousPurchasePrice()),
                TradeRouteMapper.auec(alternative.cautiousSalePrice()),
                TradeRouteMapper.auec(alternative.profit()),
                TradeRouteMapper.auec(alternative.cautiousProfit())))
        .toList();
  }
}
