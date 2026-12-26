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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A jump tunnel between two star systems.
 *
 * @param firstSystemId the system at one end
 * @param firstGateway the UEX name of the gateway there
 * @param secondSystemId the system at the other end
 * @param secondGateway the UEX name of the gateway there
 */
public record StarmapConnectionDto(
    @NotNull UUID firstSystemId,
    @NotNull String firstGateway,
    @NotNull UUID secondSystemId,
    @NotNull String secondGateway) {

  /**
   * Takes the ends of a jump connection.
   *
   * @param connection the connection of the system graph
   * @return the connection as the starmap draws it
   */
  @NotNull
  static StarmapConnectionDto of(@NotNull JumpConnection connection) {
    return new StarmapConnectionDto(
        connection.first().starSystemId(),
        connection.first().orbitName(),
        connection.second().starSystemId(),
        connection.second().orbitName());
  }

  /**
   * Whether the tunnel has an end in a star system.
   *
   * @param systemId the star system
   * @return {@code true} when either end lies there
   */
  boolean touches(@NotNull UUID systemId) {
    return firstSystemId.equals(systemId) || secondSystemId.equals(systemId);
  }
}
