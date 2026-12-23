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

package de.greluc.krt.profit.basetool.backend.travel.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A point of a leg's path (REQ-TRADE-187). */
public sealed interface PathPoint {

  /**
   * An object of the starmap: an end, a waypoint or a gateway.
   *
   * @param starmapObjectId the object
   */
  record MapObject(@NotNull UUID starmapObjectId) implements PathPoint {}

  /**
   * A gap at an end: a terminal without an object players see on the starmap.
   *
   * @param terminalId the terminal
   */
  record UnlinkedTerminal(@NotNull UUID terminalId) implements PathPoint {}

  /**
   * A gap at a gateway without an object players see on the starmap.
   *
   * @param connection the jump connection it belongs to
   * @param orbitId the gateway's orbit, which tells the end of the connection
   */
  record UnlinkedGateway(@NotNull JumpConnection connection, @NotNull UUID orbitId)
      implements PathPoint {}
}
