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

import de.greluc.krt.profit.basetool.backend.catalogue.api.StarmapPosition;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Nullable;

/**
 * A position in the frame of its star system, whose origin is the star, in whole metres.
 *
 * @param x the x coordinate
 * @param y the y coordinate
 * @param z the z coordinate
 */
public record StarmapPositionDto(long x, long y, long z) {

  /**
   * Rounds a stored position.
   *
   * @param position the position, or {@code null}
   * @return the rounded position, or {@code null} without one
   */
  @Contract("null -> null; !null -> !null")
  @Nullable
  static StarmapPositionDto of(@Nullable StarmapPosition position) {
    return position == null
        ? null
        : new StarmapPositionDto(
            Math.round(position.x()), Math.round(position.y()), Math.round(position.z()));
  }
}
