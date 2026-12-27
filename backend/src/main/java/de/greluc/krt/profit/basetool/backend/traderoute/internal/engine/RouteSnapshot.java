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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.engine;

import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingRules;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One consistent state of the data a route is planned on. Immutable, so every thread of a
 * computation reads the same state.
 *
 * @param starSystemIds the star systems that are open in the live game
 * @param terminals the commodity terminals by id
 * @param categoryIds every resource group a commodity filter can name
 * @param commodities the tradable commodities by id
 * @param loading the values loading jobs are computed with
 * @param offers what the terminals buy and sell, by terminal, commodity and side
 * @param ratings what the members report about places, terminals and offers
 */
public record RouteSnapshot(
    @NotNull @Unmodifiable Set<UUID> starSystemIds,
    @NotNull @Unmodifiable Map<UUID, RouteTerminal> terminals,
    @NotNull @Unmodifiable Set<UUID> categoryIds,
    @NotNull @Unmodifiable Map<UUID, RouteCommodity> commodities,
    @NotNull LoadingRules loading,
    @With @NotNull @Unmodifiable List<RouteOffer> offers,
    @With @NotNull RouteRatings ratings) {

  /** Copies every collection. */
  public RouteSnapshot {
    starSystemIds = Set.copyOf(starSystemIds);
    terminals = Map.copyOf(terminals);
    categoryIds = Set.copyOf(categoryIds);
    commodities = Map.copyOf(commodities);
    offers = List.copyOf(offers);
  }
}
