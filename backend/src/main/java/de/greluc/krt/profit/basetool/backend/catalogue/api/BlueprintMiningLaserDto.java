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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The values of a blueprint's crafted mining laser (REQ-P4K-105); ingredient quality does not
 * change them. Every value but the throttle minimum is a change in percent, signed as the game's
 * item texts state it; {@code null} where the catalogue states none.
 *
 * @param throttleMinimum the share of its full power, from 0 to 1, the laser can be throttled down
 *     to
 * @param instability the change of the rock's instability
 * @param optimalWindowSize the change of the optimal charge window's size
 * @param optimalWindowRate the change of the rate at which the optimal charge window fills
 * @param resistance the change of the rock's resistance
 * @param shatterDamage the change of the damage a shattering rock deals
 * @param clusterFactor the change of the cluster factor
 * @param catastrophicWindowRate the change of the rate at which the catastrophic charge window
 *     fills
 * @param inertMaterial the change of the inert material the extraction gathers: the ore filter's
 *     share negated, as the game states a filter of 40 as an inert material level of -40 %
 */
public record BlueprintMiningLaserDto(
    @Nullable Double throttleMinimum,
    @Nullable Double instability,
    @Nullable Double optimalWindowSize,
    @Nullable Double optimalWindowRate,
    @Nullable Double resistance,
    @Nullable Double shatterDamage,
    @Nullable Double clusterFactor,
    @Nullable Double catastrophicWindowRate,
    @Nullable Double inertMaterial) {

  /**
   * Maps a stored laser to its DTO.
   *
   * @param laser the stored laser
   * @return the DTO carrying the laser's values, the ore filter as the change of the inert material
   */
  @NotNull
  public static BlueprintMiningLaserDto of(@NotNull GameItemMiningLaser laser) {
    Double filter = laser.getInertFilter();
    return new BlueprintMiningLaserDto(
        laser.getThrottleMinimum(),
        laser.getInstability(),
        laser.getOptimalWindowSize(),
        laser.getOptimalWindowRate(),
        laser.getResistance(),
        laser.getShatterDamage(),
        laser.getClusterFactor(),
        laser.getCatastrophicWindowRate(),
        filter == null ? null : -filter);
  }
}
