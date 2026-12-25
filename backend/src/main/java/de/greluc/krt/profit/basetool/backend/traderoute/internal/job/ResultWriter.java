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
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.jetbrains.annotations.NotNull;

/** Makes what a job found take effect where the job's target says (REQ-TRADE-146). */
public interface ResultWriter {

  /**
   * Writes a result. One without routes and that of a job without a target change nothing.
   *
   * @param ticket the job
   * @param found what it found
   * @param wanted asked once the target can no longer change; {@code false} writes nothing
   * @return what the job answers, the result or a refusal, or nothing when it was not wanted
   */
  @NotNull
  Optional<TradeRouteResult> write(
      @NotNull JobTicket ticket, @NotNull TradeRouteResult found, @NotNull BooleanSupplier wanted);
}
