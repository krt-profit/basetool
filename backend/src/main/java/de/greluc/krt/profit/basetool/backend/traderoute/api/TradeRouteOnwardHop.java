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

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * An estimate of the best flight after a further stop: one hop with the combined hold and the cash
 * at hand then (REQ-TRADE-044, REQ-TRADE-054).
 *
 * @param terminalId where it leads
 * @param terminalName that terminal's name
 * @param placeName the name of its place, or {@code null} when nothing states one
 * @param cargo what it carries, the largest amount first
 * @param profit what it is expected to earn
 * @param cautiousProfit what it earns with the safety margin
 * @param seconds how long it takes, or {@code null} when that is unknown
 */
public record TradeRouteOnwardHop(
    @NotNull UUID terminalId,
    @NotNull String terminalName,
    @Nullable String placeName,
    @NotNull @Unmodifiable List<Cargo> cargo,
    @NotNull BigDecimal profit,
    @NotNull BigDecimal cautiousProfit,
    @Nullable Double seconds) {

  /** Copies the list. */
  public TradeRouteOnwardHop {
    cargo = List.copyOf(cargo);
  }

  /**
   * A commodity of the hop.
   *
   * @param commodityId the commodity
   * @param commodityName its name
   * @param scu how much
   */
  public record Cargo(@NotNull UUID commodityId, @NotNull String commodityName, int scu) {}
}
