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
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeCommodityFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePlaceKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalFacts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Reads the route data from the catalogue. */
@Component
@RequiredArgsConstructor
class RouteCatalogueReader {

  private final TradeCatalogueReader catalogue;
  private final CatalogueLoadingRules loading;

  /**
   * Tells when the prices were last synced (REQ-TRADE-008).
   *
   * @return the time, or {@code null} when no successful sync is recorded
   */
  @Nullable
  Instant pricesSyncedAt() {
    return catalogue.pricesSyncedAt();
  }

  /**
   * Reads the whole route data. The caller's transaction decides whether a sync can show half its
   * rows.
   *
   * @return the data, its prices limited to the terminals and commodities it holds
   */
  @NotNull
  RouteCatalogue read() {
    Map<UUID, RouteTerminal> terminals =
        catalogue.terminals().stream()
            .map(RouteCatalogueReader::terminal)
            .collect(Collectors.toMap(RouteTerminal::id, Function.identity()));
    Map<UUID, RouteCommodity> commodities =
        catalogue.commodities().stream()
            .map(RouteCatalogueReader::commodity)
            .collect(Collectors.toMap(RouteCommodity::id, Function.identity()));
    List<TradeOfferFacts> prices =
        catalogue.offers().stream()
            .filter(row ->
                terminals.containsKey(row.terminalId())
                    && commodities.containsKey(row.commodityId()))
            .toList();
    return new RouteCatalogue(
        catalogue.liveStarSystemIds(),
        terminals,
        catalogue.resourceGroupIds(),
        commodities,
        loading.from(catalogue.cargoLoading()),
        prices);
  }

  @NotNull
  private static RouteTerminal terminal(@NotNull TradeTerminalFacts facts) {
    Set<LoadingMode> modes = EnumSet.noneOf(LoadingMode.class);
    addIf(facts.autoLoad(), LoadingMode.AUTO_LOAD, modes);
    addIf(facts.loadingDock(), LoadingMode.LOADING_DOCK, modes);
    addIf(facts.freightElevator(), LoadingMode.FREIGHT_ELEVATOR, modes);
    return new RouteTerminal(
        facts.id(),
        facts.starSystemId(),
        facts.placeObjectId(),
        locationKind(facts.placeKind()),
        modes,
        facts.maxContainerScu(),
        facts.refuelling(),
        facts.armistice(),
        facts.monitored());
  }

  @NotNull
  private static RouteCommodity commodity(@NotNull TradeCommodityFacts facts) {
    Set<CommodityWarning> warnings = EnumSet.noneOf(CommodityWarning.class);
    addIf(facts.volatileInQuantumTravel(), CommodityWarning.VOLATILE_IN_QUANTUM_TRAVEL, warnings);
    addIf(facts.volatileOverTime(), CommodityWarning.VOLATILE_OVER_TIME, warnings);
    addIf(facts.explosive(), CommodityWarning.EXPLOSIVE, warnings);
    addIf(facts.buggy(), CommodityWarning.BUGGY, warnings);
    return new RouteCommodity(facts.id(), facts.resourceGroupIds(), facts.illegal(), warnings);
  }

  @NotNull
  private static LocationKind locationKind(@NotNull TradePlaceKind kind) {
    return switch (kind) {
      case SPACE_STATION -> LocationKind.SPACE_STATION;
      case CITY -> LocationKind.CITY;
      case OUTPOST -> LocationKind.OUTPOST;
      case OTHER -> LocationKind.OTHER;
    };
  }

  private static <E> void addIf(boolean stated, @NotNull E value, @NotNull Set<E> target) {
    if (stated) {
      target.add(value);
    }
  }
}
