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

package de.greluc.krt.profit.basetool.backend.traderoute.internal;

import de.greluc.krt.profit.basetool.backend.traderoute.api.TradeRouteStop;
import java.util.function.UnaryOperator;
import org.jetbrains.annotations.NotNull;

/**
 * Reaches every stop of an answer.
 *
 * @param <T> the kind of answer
 */
@FunctionalInterface
public interface AnswerWalk<T> {

  /**
   * Rebuilds an answer with other stops.
   *
   * @param answer the answer
   * @param change what to make of a stop; it is asked about each one
   * @return the answer
   */
  @NotNull
  T over(@NotNull T answer, @NotNull UnaryOperator<TradeRouteStop> change);
}
