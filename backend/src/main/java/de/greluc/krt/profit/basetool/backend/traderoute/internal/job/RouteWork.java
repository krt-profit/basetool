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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.job;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteResult;
import java.time.Instant;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import lombok.With;
import org.jetbrains.annotations.NotNull;

/** What a route job computes, on one thread. */
@FunctionalInterface
public interface RouteWork {

  /**
   * Computes.
   *
   * @param improved takes the best result so far, which is described only when it is published
   * @param stopped asked again and again; once it says yes, the best found so far is the result
   * @return what was found
   */
  @NotNull
  Outcome run(
      @NotNull Consumer<Supplier<TradeRouteResult>> improved, @NotNull BooleanSupplier stopped);

  /**
   * What a computation found.
   *
   * @param result the result
   * @param complete whether it ran to its end
   * @param currentUntil when the first price it uses changes its age band
   */
  record Outcome(
      @With @NotNull TradeRouteResult result, boolean complete, @NotNull Instant currentUntil) {}
}
