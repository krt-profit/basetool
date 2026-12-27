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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCatalogueReader;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteRequest;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Checks the systems, terminals, categories and commodities a request names against the current
 * data (REQ-TRADE-023 to REQ-TRADE-025).
 */
@Component
@RequiredArgsConstructor
class RouteReferenceResolver {

  private static final String UNKNOWN_TERMINAL = "error.traderoute.unknown.terminal";
  private static final String UNKNOWN_COMMODITY = "error.traderoute.unknown.commodity";

  private final TradeCatalogueReader catalogue;

  /**
   * Refuses the first unknown id and drops what has no effect: a forced terminal that is also
   * excluded, and an exclusion the catalogue knows but the snapshot does not offer.
   *
   * @param request the request
   * @param snapshot the current data
   * @return the request with the terminals and commodities that count
   * @throws TradeRouteProblemException when an id names nothing the member may use
   */
  @NotNull
  RouteRequest resolve(@NotNull RouteRequest request, @NotNull RouteSnapshot snapshot) {
    Set<UUID> terminals = snapshot.terminals().keySet();
    requireKnown("/startTerminalId", UNKNOWN_TERMINAL, given(request.startTerminalId()), terminals);
    requireKnown("/endTerminalId", UNKNOWN_TERMINAL, given(request.endTerminalId()), terminals);
    requireKnown(
        "/places/starSystemIds",
        "error.traderoute.unknown.starSystem",
        request.places().starSystemIds(),
        snapshot.starSystemIds());
    Set<UUID> forced =
        select(request.forcedTerminalIds(), id -> !request.excludedTerminalIds().contains(id));
    requireKnown("/forcedTerminalIds", UNKNOWN_TERMINAL, forced, terminals);
    return request
        .withForcedTerminalIds(forced)
        .withExcludedTerminalIds(
            effectiveExclusions(
                "/excludedTerminalIds",
                UNKNOWN_TERMINAL,
                request.excludedTerminalIds(),
                terminals,
                catalogue::knownTerminalIds))
        .withCommodities(commodities(request.commodities(), snapshot));
  }

  /**
   * Refuses the first stop of an edited route that no longer exists.
   *
   * @param stops the terminals of the route
   * @param snapshot the current data
   * @throws TradeRouteProblemException when one is unknown
   */
  void requireStops(@NotNull Collection<UUID> stops, @NotNull RouteSnapshot snapshot) {
    requireKnown("/edit/stops", UNKNOWN_TERMINAL, stops, snapshot.terminals().keySet());
  }

  @NotNull
  private RouteCommodityFilters commodities(
      @NotNull RouteCommodityFilters filters, @NotNull RouteSnapshot snapshot) {
    Set<UUID> commodities = snapshot.commodities().keySet();
    requireKnown(
        "/commodities/categoryIds",
        "error.traderoute.unknown.category",
        filters.categoryIds(),
        snapshot.categoryIds());
    requireKnown("/commodities/includedIds", UNKNOWN_COMMODITY, filters.includedIds(), commodities);
    return filters.withExcludedIds(
        effectiveExclusions(
            "/commodities/excludedIds",
            UNKNOWN_COMMODITY,
            filters.excludedIds(),
            commodities,
            catalogue::knownCommodityIds));
  }

  @NotNull
  private static Set<UUID> effectiveExclusions(
      @NotNull String pointer,
      @NotNull String messageKey,
      @NotNull Set<UUID> excluded,
      @NotNull Set<UUID> offered,
      @NotNull Function<Set<UUID>, Set<UUID>> knownOf) {
    Set<UUID> withdrawn = select(excluded, id -> !offered.contains(id));
    if (withdrawn.isEmpty()) {
      return excluded;
    }
    requireKnown(pointer, messageKey, withdrawn, knownOf.apply(withdrawn));
    return select(excluded, offered::contains);
  }

  private static void requireKnown(
      @NotNull String pointer,
      @NotNull String messageKey,
      @NotNull Collection<UUID> asked,
      @NotNull Set<UUID> known) {
    for (UUID id : asked) {
      if (!known.contains(id)) {
        throw TradeRouteProblemException.unknownReference(messageKey, pointer, id);
      }
    }
  }

  /** Keeps the order of the request, which decides which unknown id is the first. */
  @NotNull
  private static Set<UUID> select(@NotNull Set<UUID> ids, @NotNull Predicate<UUID> wanted) {
    return ids.stream().filter(wanted).collect(Collectors.toCollection(LinkedHashSet::new));
  }

  @NotNull
  private static List<UUID> given(@Nullable UUID id) {
    return id == null ? List.of() : List.of(id);
  }
}
