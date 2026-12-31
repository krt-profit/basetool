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

package de.greluc.krt.profit.basetool.backend.traderoute.web;

import de.greluc.krt.profit.basetool.backend.traderoute.api.MemberFlight;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemCode;
import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteProblemException;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.ResponseEntity;

/** The web planner checks for a running flight even when none is expected. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class CurrentFlight {

  /** Returns 204 only for an absent flight on a successful access check. */
  @NotNull
  static ResponseEntity<MemberFlight> read(@NotNull Supplier<MemberFlight> lookup) {
    try {
      return ResponseEntity.ok(lookup.get());
    } catch (TradeRouteProblemException e) {
      if (e.getProblemCode() == TradeRouteProblemCode.TRADE_ROUTE_NO_FLIGHT) {
        return ResponseEntity.noContent().build();
      }
      throw e;
    }
  }
}
