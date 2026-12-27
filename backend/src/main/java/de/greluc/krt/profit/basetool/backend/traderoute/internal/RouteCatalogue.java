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

import de.greluc.krt.profit.basetool.backend.catalogue.api.TradeOfferFacts;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteCommodity;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.RouteTerminal;
import de.greluc.krt.profit.basetool.backend.traderoute.internal.engine.loading.LoadingRules;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What the catalogue stores of the route data, its prices as reported and not judged by their age,
 * so that it depends on the stored rows alone (REQ-TRADE-043).
 *
 * @param starSystemIds the live star systems
 * @param terminals the terminals a route may stop at, by id
 * @param categoryIds the resource groups
 * @param commodities the tradable commodities, by id
 * @param loading the loading rules
 * @param prices the price rows of these terminals and commodities, in a fixed order
 */
public record RouteCatalogue(
    @NotNull @Unmodifiable Set<UUID> starSystemIds,
    @NotNull @Unmodifiable Map<UUID, RouteTerminal> terminals,
    @NotNull @Unmodifiable Set<UUID> categoryIds,
    @NotNull @Unmodifiable Map<UUID, RouteCommodity> commodities,
    @NotNull LoadingRules loading,
    @NotNull @Unmodifiable List<TradeOfferFacts> prices) {

  /** Copies every collection. */
  public RouteCatalogue {
    starSystemIds = Set.copyOf(starSystemIds);
    terminals = Map.copyOf(terminals);
    categoryIds = Set.copyOf(categoryIds);
    commodities = Map.copyOf(commodities);
    prices = List.copyOf(prices);
  }
}
