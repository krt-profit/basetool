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

/** What happens to the cargo of the base when its stops change (REQ-TRADE-044). */
public enum RouteCargoMode {
  /** All of it is planned anew. */
  REPLAN,
  /** The last full plan stays as far as it still works (REQ-TRADE-057). */
  KEEP,
  /** What is bought before the former last stop stays when a stop is appended (REQ-TRADE-056). */
  HOLD,
  /** It stays and the taken alternatives join it (REQ-TRADE-060). */
  ADD
}
