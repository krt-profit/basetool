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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * A client's change set as a list of ops that knows which of them take an entry away, so that the
 * confirmation page can name removals as such (REQ-XCH-021).
 *
 * @param <O> the resource's op
 */
public interface ExchangeOpSet<O> {

  /**
   * The ops in the order they were sent.
   *
   * @return the ops
   */
  @NotNull
  List<O> ops();

  /**
   * Whether an op takes an entry of the member away.
   *
   * @param op one of the set's ops
   * @return {@code false} for an op that adds or changes one
   */
  boolean removes(@NotNull O op);

  /**
   * Counts the entries the set takes away, or took away.
   *
   * @param result what the set does, or did
   * @return how many of the applied ops remove an entry
   */
  default int removed(@NotNull ExchangeChangeResultDto result) {
    return Math.toIntExact(result.appliedOf(ops()).filter(this::removes).count());
  }
}
