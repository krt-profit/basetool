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

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Objects;
import lombok.With;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a ship can do on a route, as explicit values that need neither its hangar ship nor its
 * loadout (REQ-TRADE-087).
 *
 * @param scu its whole hold, the reserve included
 * @param containerSizes the box sizes it takes in SCU, empty when nothing states them
 * @param scuEstimated whether the type's hold stands in, since the capacity of a cargo grid is not
 *     known (REQ-TRADE-018)
 * @param drive its quantum drive, or {@code null} when it is unknown
 */
public record RouteShipValues(
    @Min(0) @Max(RouteRequestLimits.MAX_HOLD_SCU) int scu,
    @NotNull @Unmodifiable @Size(max = RouteRequestLimits.MAX_CONTAINER_SIZES)
        List<@NotNull @Min(1) @Max(RouteRequestLimits.LARGEST_CONTAINER_SCU) Integer>
            containerSizes,
    boolean scuEstimated,
    @With @Nullable @Valid RouteShipDrive drive) {

  /** Copies the sizes; missing ones are none. */
  public RouteShipValues {
    containerSizes = containerSizes == null ? List.of() : List.copyOf(containerSizes);
  }

  /**
   * Tells whether a duration computed with them is an estimate (REQ-TRADE-016).
   *
   * @return {@code true} when something stands in for the hold or for the drive
   */
  public boolean restOnEstimate() {
    return scuEstimated || (drive != null && !drive.estimates().isEmpty());
  }

  /**
   * Whether a ship with other values carries and flies the same (REQ-TRADE-133). Where the drive
   * comes from, what is estimated and which game version stated it do not count.
   *
   * @param other the other values
   * @return {@code false} when the hold, its box sizes, the drive or the drive's values differ
   */
  public boolean performsLike(@NotNull RouteShipValues other) {
    return scu == other.scu
        && containerSizes.equals(other.containerSizes)
        && isSameDrive(drive, other.drive);
  }

  private static boolean isSameDrive(@Nullable RouteShipDrive one, @Nullable RouteShipDrive other) {
    if (one == null || other == null) {
      return one == null && other == null;
    }
    return Objects.equals(one.itemId(), other.itemId()) && one.values().equals(other.values());
  }
}
