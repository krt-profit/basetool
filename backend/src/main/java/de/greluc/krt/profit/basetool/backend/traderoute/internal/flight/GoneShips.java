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

package de.greluc.krt.profit.basetool.backend.traderoute.internal.flight;

import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;

/** Forgets the hangar ships of mission fleets that left the hangar (REQ-TRADE-154). */
public interface GoneShips {

  /**
   * Forgets them in every mission route and its flight, each route in a transaction of its own.
   *
   * @param failed receives the reason for each route that could not be written
   * @return how many mission routes named such a ship, themselves or in their flight
   */
  int forget(@NotNull Consumer<RuntimeException> failed);
}
