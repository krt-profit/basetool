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

import de.greluc.krt.profit.basetool.backend.travel.api.DriveEstimate;
import de.greluc.krt.profit.basetool.backend.travel.api.DriveSource;
import de.greluc.krt.profit.basetool.backend.travel.api.ShipDrive;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The quantum drive a measurement's time is computed with (REQ-TRADE-019).
 *
 * @param gameItemId the drive's item, or {@code null} when the catalogue names none
 * @param source where the drive comes from
 * @param estimates why its values are an estimate, empty when they are the drive's own
 */
public record MeasuredDriveDto(
    @Nullable UUID gameItemId,
    @NotNull DriveSource source,
    @NotNull @Unmodifiable Set<DriveEstimate> estimates) {

  /** Copies the set. */
  public MeasuredDriveDto {
    estimates = Set.copyOf(estimates);
  }

  /**
   * Takes the drive of a ship.
   *
   * @param drive the drive
   * @return the drive a measurement names
   */
  @NotNull
  static MeasuredDriveDto of(@NotNull ShipDrive.Known drive) {
    return new MeasuredDriveDto(drive.gameItemId(), drive.source(), drive.estimates());
  }
}
