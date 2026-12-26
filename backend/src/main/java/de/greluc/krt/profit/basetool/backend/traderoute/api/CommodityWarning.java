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

/** Why a commodity is a warning commodity, off by default in a request (REQ-TRADE-025). */
public enum CommodityWarning {

  /** The cargo reacts to quantum travel. */
  VOLATILE_IN_QUANTUM_TRAVEL,

  /** The cargo decays over time. */
  VOLATILE_OVER_TIME,

  /** The cargo explodes. */
  EXPLOSIVE,

  /** The commodity is faulty in the game. */
  BUGGY
}
