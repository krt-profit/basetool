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

import de.greluc.krt.profit.basetool.backend.traderoute.api.CommodityWarning;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A tradable commodity with what the commodity filters read (REQ-TRADE-025).
 *
 * @param id the commodity's id
 * @param categoryIds its resource group and every group above it; empty without a group
 * @param illegal whether the commodity is illegal
 * @param warnings why it is a warning commodity; empty when it is none
 */
public record RouteCommodity(
    @NotNull UUID id,
    @NotNull @Unmodifiable Set<UUID> categoryIds,
    boolean illegal,
    @NotNull @Unmodifiable Set<CommodityWarning> warnings) {

  /** Copies the groups and warnings. */
  public RouteCommodity {
    categoryIds = Set.copyOf(categoryIds);
    warnings = Set.copyOf(warnings);
  }
}
