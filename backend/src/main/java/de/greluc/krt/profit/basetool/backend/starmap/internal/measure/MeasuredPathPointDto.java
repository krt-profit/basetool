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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpConnection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JumpGateway;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A point of a path the map draws.
 *
 * @param starmapObjectId the object it lies at, or {@code null} where the map has none
 * @param gateway the name of a gateway the map has no object for, or {@code null}
 */
public record MeasuredPathPointDto(@Nullable UUID starmapObjectId, @Nullable String gateway) {

  /**
   * Takes a point of a path.
   *
   * @param point the point
   * @param shown the objects the map shows
   * @return the point the map draws
   */
  @NotNull
  static MeasuredPathPointDto of(@NotNull PathPoint point, @NotNull Set<UUID> shown) {
    return switch (point) {
      case PathPoint.MapObject(UUID objectId) ->
          new MeasuredPathPointDto(shown.contains(objectId) ? objectId : null, null);
      case PathPoint.UnlinkedGateway(JumpConnection connection, UUID orbitId) ->
          new MeasuredPathPointDto(null, gatewayAt(connection, orbitId).orbitName());
      case PathPoint.UnlinkedTerminal _ -> new MeasuredPathPointDto(null, null);
    };
  }

  @NotNull
  private static JumpGateway gatewayAt(@NotNull JumpConnection connection, @NotNull UUID orbitId) {
    return connection.first().orbitId().equals(orbitId) ? connection.first() : connection.second();
  }
}
