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

package de.greluc.krt.profit.basetool.backend.traderoute.api;

import de.greluc.krt.profit.basetool.backend.kernel.DtoConstraints;
import de.greluc.krt.profit.basetool.backend.kernel.RequestSets;
import de.greluc.krt.profit.basetool.technical.ExactIntegerDeserializer;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.Unmodifiable;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * Which commodities a route may trade and how many may travel together (REQ-TRADE-025).
 *
 * @param categoryIds the resource groups, subgroups included; empty for all
 * @param includedIds the only commodities to trade, whatever the other settings; empty for no such
 *     limit
 * @param excludedIds the commodities never to trade, whatever the other settings
 * @param illegalAllowed whether illegal commodities may be traded
 * @param warningAllowed whether warning commodities may be traded
 * @param maxDistinctCommodities distinct commodities allowed aboard each ship at once, zero for
 *     unlimited. A stored filter without the field is unrestricted.
 */
public record RouteCommodityFilters(
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> categoryIds,
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> includedIds,
    @With @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> excludedIds,
    boolean illegalAllowed,
    boolean warningAllowed,
    @With @Min(0) @JsonDeserialize(using = ExactIntegerDeserializer.class)
        Integer maxDistinctCommodities) {

  /** The Exchange defaults leave the number aboard unrestricted. */
  public static final RouteCommodityFilters UNLIMITED =
      new RouteCommodityFilters(Set.of(), Set.of(), Set.of(), false, false, 0);

  /** A fresh planner request without a commodity filter uses this limit. */
  public static final RouteCommodityFilters DEFAULT =
      UNLIMITED.withMaxDistinctCommodities(RouteRequestLimits.DEFAULT_MAX_DISTINCT_COMMODITIES);

  /** Copies the lists and fills in what the request leaves out. */
  public RouteCommodityFilters {
    categoryIds = RequestSets.copyOr(categoryIds, Set.of());
    includedIds = RequestSets.copyOr(includedIds, Set.of());
    excludedIds = RequestSets.copyOr(excludedIds, Set.of());
    maxDistinctCommodities = maxDistinctCommodities == null ? 0 : maxDistinctCommodities;
  }
}
