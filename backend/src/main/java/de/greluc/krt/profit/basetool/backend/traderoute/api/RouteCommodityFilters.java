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
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;
import lombok.With;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Which commodities a route may trade (REQ-TRADE-025). A value left out means a fresh form's.
 *
 * @param categoryIds the resource groups, subgroups included; empty for all
 * @param includedIds the only commodities to trade, whatever the other settings; empty for no such
 *     limit
 * @param excludedIds the commodities never to trade, whatever the other settings
 * @param illegalAllowed whether illegal commodities may be traded
 * @param warningAllowed whether warning commodities may be traded
 */
public record RouteCommodityFilters(
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> categoryIds,
    @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> includedIds,
    @With @Unmodifiable @Size(max = DtoConstraints.MAX_LISTED) Set<@NotNull UUID> excludedIds,
    boolean illegalAllowed,
    boolean warningAllowed) {

  /** The filters of a fresh form: every commodity but illegal and warning ones. */
  public static final RouteCommodityFilters DEFAULT =
      new RouteCommodityFilters(Set.of(), Set.of(), Set.of(), false, false);

  /** Copies the lists and fills in what the request leaves out. */
  public RouteCommodityFilters {
    categoryIds = RequestSets.copyOr(categoryIds, Set.of());
    includedIds = RequestSets.copyOr(includedIds, Set.of());
    excludedIds = RequestSets.copyOr(excludedIds, Set.of());
  }
}
