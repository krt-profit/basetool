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

package de.greluc.krt.profit.basetool.frontend.traderoute.client;

import de.greluc.krt.profit.basetool.frontend.kernel.backend.BackendServiceException;
import de.greluc.krt.profit.basetool.frontend.kernel.web.SectionFallback;
import de.greluc.krt.profit.basetool.frontend.traderoute.model.MemberFlight;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** Reads a flight that may not run. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class RunningFlight {

  /** The problem code of a route or member without a running flight. */
  private static final String NO_FLIGHT = "TRADE_ROUTE_NO_FLIGHT";

  /**
   * Tells the backend's answer that nobody flies from its failures.
   *
   * @param read asks the backend
   * @return the flight, empty when none runs
   */
  @NotNull
  static Optional<MemberFlight> of(@NotNull Supplier<MemberFlight> read) {
    try {
      return Optional.ofNullable(read.get());
    } catch (BackendServiceException e) {
      SectionFallback.rethrowHandOff(e);
      if (NO_FLIGHT.equals(e.getProblemCode())) {
        return Optional.empty();
      }
      throw e;
    }
  }
}
