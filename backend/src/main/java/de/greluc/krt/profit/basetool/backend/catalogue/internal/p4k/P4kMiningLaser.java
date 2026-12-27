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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The values of an item's mining laser component (REQ-P4K-105). Each modifier is the change in
 * percent the game applies to the value it names; {@code null} where the catalogue states none.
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
 * @param inertFilter the share in percent of inert material the ore filter keeps out of the
 *     extraction
 * @param origin the strictest origin of the cells the stated values are read from
 * @param unreadable the paths of the fields whose value the catalogue states but the import cannot
 *     read, such as a modifier of another kind than a multiplicative one; empty when every stated
 *     value is read
 */
public record P4kMiningLaser(
    @Nullable Double throttleMinimum,
    @Nullable Double instability,
    @Nullable Double optimalWindowSize,
    @Nullable Double optimalWindowRate,
    @Nullable Double resistance,
    @Nullable Double shatterDamage,
    @Nullable Double clusterFactor,
    @Nullable Double catastrophicWindowRate,
    @Nullable Double inertFilter,
    @NotNull P4kValueOrigin origin,
    @NotNull @Unmodifiable Set<String> unreadable) {

  /** Copies the unreadable fields. */
  public P4kMiningLaser {
    unreadable = Set.copyOf(unreadable);
  }

  /**
   * Whether the laser states at least one value.
   *
   * @return {@code true} when one of the throttle minimum and the modifiers is not {@code null}
   */
  public boolean statesValue() {
    return Stream.of(
            throttleMinimum,
            instability,
            optimalWindowSize,
            optimalWindowRate,
            resistance,
            shatterDamage,
            clusterFactor,
            catastrophicWindowRate,
            inertFilter)
        .anyMatch(value -> value != null);
  }
}
