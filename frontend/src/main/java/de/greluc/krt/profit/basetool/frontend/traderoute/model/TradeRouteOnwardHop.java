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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Frontend mirror of the backend {@code TradeRouteOnwardHop}: an estimate of the best flight after
 * a further stop: one hop with the combined hold and the cash at hand then (REQ-TRADE-044,
 * REQ-TRADE-054).
 *
 * @param terminalId where it leads
 * @param terminalName that terminal's name
 * @param placeName the name of its place, or {@code null} when nothing states one
 * @param cargo what it carries, the largest amount first
 * @param profit what it is expected to earn
 * @param cautiousProfit what it earns with the safety margin
 * @param seconds how long it takes, or {@code null} when that is unknown
 */
@DtoMirror
public record TradeRouteOnwardHop(
    UUID terminalId,
    String terminalName,
    String placeName,
    List<Cargo> cargo,
    BigDecimal profit,
    BigDecimal cautiousProfit,
    Double seconds) {

  /**
   * A commodity of the hop.
   *
   * @param commodityId the commodity
   * @param commodityName its name
   * @param scu how much
   */
  public record Cargo(UUID commodityId, String commodityName, int scu) {}
}
