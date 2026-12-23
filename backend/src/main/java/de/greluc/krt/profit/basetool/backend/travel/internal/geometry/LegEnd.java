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

package de.greluc.krt.profit.basetool.backend.travel.internal.geometry;

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import de.greluc.krt.profit.basetool.backend.travel.api.PathPoint;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An end of a leg with what is known of its place.
 *
 * @param point what stands for the end in the leg's path
 * @param starSystemId the UEX star system, or {@code null} when unknown
 * @param orbitId the UEX orbit, or {@code null} when unknown
 * @param position the position in the star system's frame, or {@code null} when unknown
 * @param ground the body whose surface the end stands on, or {@code null} when it stands on none
 * @param positionedBy the object around the end whose position stands in for its unknown one, or
 *     {@code null} when the position is its own or unknown
 */
record LegEnd(
    @NotNull PathPoint point,
    @Nullable UUID starSystemId,
    @Nullable UUID orbitId,
    @Nullable StarmapPosition position,
    @Nullable Body ground,
    @Nullable UUID positionedBy) {

  /**
   * Builds an end whose place nothing gives a position for.
   *
   * @param point what stands for the end in the leg's path
   * @param starSystemId the UEX star system, or {@code null} when unknown
   * @param orbitId the UEX orbit, or {@code null} when unknown
   * @return the end
   */
  @NotNull
  static LegEnd unplaced(
      @NotNull PathPoint point, @Nullable UUID starSystemId, @Nullable UUID orbitId) {
    return new LegEnd(point, starSystemId, orbitId, null, null, null);
  }

  /**
   * Whether another end has the same position only because the same object gives both.
   *
   * @param other the other end
   * @return {@code true} when the positions say nothing about the way between the ends
   */
  boolean sharesStandInWith(@NotNull LegEnd other) {
    if (positionedBy == null && other.positionedBy == null) {
      return false;
    }
    UUID anchor = anchor();
    return anchor != null && anchor.equals(other.anchor());
  }

  @Nullable
  private UUID anchor() {
    if (positionedBy != null) {
      return positionedBy;
    }
    return point instanceof PathPoint.MapObject(UUID objectId) ? objectId : null;
  }
}
