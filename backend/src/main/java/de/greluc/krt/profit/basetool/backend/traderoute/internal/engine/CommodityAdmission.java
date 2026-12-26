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

import de.greluc.krt.profit.basetool.backend.traderoute.api.RouteCommodityFilters;
import java.util.Collections;
import org.jetbrains.annotations.NotNull;

/**
 * Decides which commodities a route may trade (REQ-TRADE-025): an exclusion beats everything, the
 * list of the only commodities beats the category, illegal and warning settings.
 *
 * @param filters the request's commodity filters
 */
public record CommodityAdmission(@NotNull RouteCommodityFilters filters) {

  /**
   * Judges one commodity.
   *
   * @param commodity the commodity
   * @return whether it may be traded; marked when it is listed but fails another setting
   */
  @NotNull
  public Admission judge(@NotNull RouteCommodity commodity) {
    boolean listed = filters.includedIds().contains(commodity.id());
    boolean onlyListed = !filters.includedIds().isEmpty();
    if (filters.excludedIds().contains(commodity.id()) || (onlyListed && !listed)) {
      return Admission.REFUSED;
    }
    return Admission.of(passesSettings(commodity), listed);
  }

  private boolean passesSettings(@NotNull RouteCommodity commodity) {
    boolean inCategory =
        filters.categoryIds().isEmpty()
            || !Collections.disjoint(filters.categoryIds(), commodity.categoryIds());
    return inCategory
        && (filters.illegalAllowed() || !commodity.illegal())
        && (filters.warningAllowed() || commodity.warnings().isEmpty());
  }
}
