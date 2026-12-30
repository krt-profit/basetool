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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.edit;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueLabels;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalLabel;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteAlternative;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidate;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteCandidates;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteChangeLine;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteFigures;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteOnwardHop;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.ComputedRoute;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteDescriber;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.RouteNames;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.TravelLegTimes;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.ExtraTrade;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.OnwardHop;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.search.StopSuggestion;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.flown.PlannedTrade;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Describes what a member can choose from: terminals for a further stop and more cargo. */
@Component
@RequiredArgsConstructor
class StopChoices {

  private final RouteDescriber describer;
  private final RouteDiffer differ;
  private final TradeCatalogueLabels labels;
  private final Clock clock;

  /**
   * Describes the terminals for a further stop (REQ-TRADE-053 to REQ-TRADE-055, REQ-TRADE-061).
   *
   * @param found the terminals
   * @param now the figures of the route without the stop, or {@code null} for a single stop
   * @param edit the edit
   * @param legs the legs the routes were computed on
   * @return the rankings
   */
  @NotNull
  TradeRouteCandidates describe(
      @NotNull List<StopSuggestion> found,
      @Nullable TradeRouteFigures now,
      @NotNull PreparedEdit edit,
      @NotNull TravelLegTimes legs) {
    List<TradeRoute> routes =
        describer
            .describe(
                found.stream().map(stop -> ComputedRoute.of(stop.route(), legs)).toList(),
                edit.request())
            .stream()
            .map(edit::shown)
            .toList();
    RouteNames names = namesOf(found);
    Set<UUID> expired = edit.request().data().expiredTerminalsAt(clock.instant());
    List<Choice> choices =
        IntStream.range(0, found.size())
            .mapToObj(index ->
                new Choice(
                    found.get(index),
                    candidate(found.get(index), routes.get(index), edit, names, expired)))
            .toList();
    return new TradeRouteCandidates(
        now,
        ranked(choices, StopSuggestion::rank),
        edit.inputs().onward() ? ranked(choices, StopSuggestion::onwardRank) : null,
        choices.stream()
            .map(Choice::candidate)
            .filter(choice -> edit.missingForced().contains(choice.stop().terminalId()))
            .toList());
  }

  /**
   * Describes what else a stop can load (REQ-TRADE-060).
   *
   * @param found the trades
   * @param edit the edit
   * @return the alternatives in the same order
   */
  @NotNull
  List<TradeRouteAlternative> describe(
      @NotNull List<ExtraTrade> found, @NotNull PreparedEdit edit) {
    StopSequence sequence = edit.sequence();
    Map<UUID, String> commodities =
        labels.commodityNames(
            found.stream().map(ExtraTrade::commodityId).collect(Collectors.toSet()));
    Map<UUID, TradeTerminalLabel> terminals =
        labels.terminalLabels(Set.copyOf(sequence.terminalIds()));
    RouteNames names = new RouteNames(terminals, commodities);
    return found.stream()
        .map(trade -> {
          UUID buyer = sequence.terminalAt(trade.sellStop());
          return new TradeRouteAlternative(
              trade.commodityId(),
              names.commodity(trade.commodityId()),
              edit.shownStop(trade.buyStop()),
              edit.shownStop(trade.sellStop()),
              buyer,
              names.terminal(buyer).name(),
              trade.expected().scu(),
              RouteDescriber.money(trade.expected().purchasePrice()),
              RouteDescriber.money(trade.expected().salePrice()),
              RouteDescriber.money(trade.cautious().purchasePrice()),
              RouteDescriber.money(trade.cautious().salePrice()),
              RouteDescriber.money(trade.expected().profit()),
              RouteDescriber.money(trade.cautious().profit()));
        })
        .toList();
  }

  @NotNull
  private static TradeRouteOnwardHop describe(@NotNull OnwardHop hop, @NotNull RouteNames names) {
    TradeTerminalLabel target = names.terminal(hop.terminalId());
    return new TradeRouteOnwardHop(
        hop.terminalId(),
        target.name(),
        target.placeName(),
        hop.cargo().stream()
            .map(cargo ->
                new TradeRouteOnwardHop.Cargo(
                    cargo.commodityId(), names.commodity(cargo.commodityId()), cargo.scu()))
            .toList(),
        RouteDescriber.money(hop.expectedProfit()),
        RouteDescriber.money(hop.profit()),
        Double.isNaN(hop.seconds()) ? null : hop.seconds());
  }

  /** Lists the terminals a ranking shows, the best first. */
  @NotNull
  private static List<TradeRouteCandidate> ranked(
      @NotNull List<Choice> choices, @NotNull Function<StopSuggestion, @Nullable Integer> rank) {
    return choices.stream()
        .map(choice -> choice.candidate().withRank(rank.apply(choice.suggestion())))
        .filter(candidate -> candidate.rank() != null)
        .sorted(Comparator.comparing(TradeRouteCandidate::rank))
        .toList();
  }

  @NotNull
  private TradeRouteCandidate candidate(
      @NotNull StopSuggestion suggestion,
      @NotNull TradeRoute route,
      @NotNull PreparedEdit edit,
      @NotNull RouteNames names,
      @NotNull Set<UUID> expired) {
    int landing = Objects.requireNonNull(edit.inputs().position());
    TradeRouteStop stop = route.stops().get(edit.shownStop(landing));
    List<TradeRouteChangeLine> lines = changes(route, edit);
    return new TradeRouteCandidate(
        stop,
        null,
        TradeRouteFigures.of(route),
        suggestion.overTimeLimit(),
        suggestion.reachesMinimumProfit(),
        suggestion.onward() == null ? null : describe(suggestion.onward(), names),
        soldAt(stop, lines, line -> wasLoaded(line, lines)),
        soldAt(stop, lines, line -> !wasLoaded(line, lines)),
        (int) lines.stream().filter(StopChoices::isChangedPurchase).count(),
        expired.contains(stop.terminalId()));
  }

  /** Compares the cargo with the one before; without a base nothing counts as changed. */
  @NotNull
  private List<TradeRouteChangeLine> changes(
      @NotNull TradeRoute route, @NotNull PreparedEdit edit) {
    return edit.inputs().before() == null
        ? List.of()
        : differ.compare(edit.shownPlanned(), PlannedTrade.of(route), false, _ -> true);
  }

  @NotNull
  private static List<TradeRouteChangeLine> soldAt(
      @NotNull TradeRouteStop stop,
      @NotNull List<TradeRouteChangeLine> lines,
      @NotNull Predicate<TradeRouteChangeLine> wanted) {
    return lines.stream()
        .filter(line -> line.sellTerminalId().equals(stop.terminalId()))
        .filter(wanted)
        .toList();
  }

  /** Whether the route before bought the same commodity at the same terminal. */
  private static boolean wasLoaded(
      @NotNull TradeRouteChangeLine line, @NotNull List<TradeRouteChangeLine> lines) {
    return lines.stream()
        .anyMatch(other ->
            other.scuBefore() > 0
                && other.commodityId().equals(line.commodityId())
                && other.buyTerminalId().equals(line.buyTerminalId()));
  }

  private static boolean isChangedPurchase(@NotNull TradeRouteChangeLine line) {
    return line.scuBefore() > 0 && line.status() != TradeRouteChangeLine.Status.UNCHANGED;
  }

  @NotNull
  private RouteNames namesOf(@NotNull List<StopSuggestion> found) {
    List<OnwardHop> hops =
        found.stream().flatMap(stop -> Stream.ofNullable(stop.onward())).toList();
    return new RouteNames(
        labels.terminalLabels(hops.stream().map(OnwardHop::terminalId).collect(Collectors.toSet())),
        labels.commodityNames(
            hops.stream()
                .flatMap(hop -> hop.cargo().stream())
                .map(OnwardHop.Cargo::commodityId)
                .collect(Collectors.toSet())));
  }

  /** A terminal as found and as shown. */
  private record Choice(
      @NotNull StopSuggestion suggestion, @NotNull TradeRouteCandidate candidate) {}
}
