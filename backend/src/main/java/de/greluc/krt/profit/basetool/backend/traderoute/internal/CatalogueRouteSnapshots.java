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
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradePlaceKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeTerminalFacts;
import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LoadingMode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.LocationKind;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshot;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteSnapshotSource;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Builds the engine's snapshot from the catalogue. */
@Component
@RequiredArgsConstructor
class CatalogueRouteSnapshots implements RouteSnapshotSource {

  private final TradeCatalogueReader catalogue;

  /**
   * Reads the whole snapshot in one repeatable-read transaction, so no sync shows half its rows.
   *
   * @return the snapshot
   */
  @NotNull
  @Override
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public RouteSnapshot current() {
    return new RouteSnapshot(
        catalogue.liveStarSystemIds(),
        catalogue.terminals().stream()
            .map(CatalogueRouteSnapshots::terminal)
            .collect(Collectors.toMap(RouteTerminal::id, Function.identity())),
        catalogue.resourceGroupIds(),
        catalogue.commodities().stream()
            .map(CatalogueRouteSnapshots::commodity)
            .collect(Collectors.toMap(RouteCommodity::id, Function.identity())));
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
