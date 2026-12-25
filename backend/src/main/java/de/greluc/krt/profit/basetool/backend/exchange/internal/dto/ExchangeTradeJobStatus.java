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

/** Where a route job of a client stands (REQ-TXCH-011, REQ-TXCH-018). */
public enum ExchangeTradeJobStatus {
  /** It waits for a free slot. */
  QUEUED,
  /** It computes. */
  RUNNING,
  /** It is done. */
  COMPLETED,
  /** The deadline ended it; the best found by then is its result. */
  DEADLINE,
  /** The member ended it; the best found by then is its result. */
  STOPPED,
  /** A newer search of the client replaced it. */
  DISCARDED,
  /** It broke off without a result and has to be started again. */
  ABORTED,
  /** The edited flight changed meanwhile; nothing was applied. */
  FLIGHT_CHANGED
}
