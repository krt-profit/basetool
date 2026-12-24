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

import jakarta.validation.constraints.PositiveOrZero;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The default mounts of an item on one vehicle, one row of {@code
 * defaultMountEditability.byVehicle[]} (REQ-P4K-084).
 *
 * @param vehicleGuid the vehicle's GUID, or {@code null} when the row names none
 * @param editable the mounts on a port flagged editable; never negative
 * @param fixed the mounts on a port flagged uneditable; never negative
 */
public record P4kVehicleMounts(
    @Nullable String vehicleGuid,
    @jakarta.validation.constraints.NotNull @PositiveOrZero @NotNull Integer editable,
    @jakarta.validation.constraints.NotNull @PositiveOrZero @NotNull Integer fixed) {

  /**
   * Refuses a row without its counts.
   *
   * @param vehicleGuid the vehicle's GUID, or {@code null}
   * @param editable the editable mounts
   * @param fixed the uneditable mounts
   * @throws IllegalArgumentException when a count is missing or negative
   */
  public P4kVehicleMounts {
    if (isNoCount(editable) || isNoCount(fixed)) {
      throw new IllegalArgumentException("Mounts are counted from zero.");
    }
  }

  private static boolean isNoCount(@Nullable Integer count) {
    return count == null || count < 0;
  }
}
