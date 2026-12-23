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

package de.greluc.krt.profit.basetool.backend.travel.internal.drive;

import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** Builds the catalogue facts of quantum drives. */
final class DriveFactsBuilder {

  private DriveFactsBuilder() {}

  /**
   * Builds a selectable drive with all its values.
   *
   * @param size its size, or {@code null}
   * @param drive its values
   * @return the facts of a fresh item
   */
  static QuantumDriveFacts drive(@Nullable Integer size, QuantumDrive drive) {
    return drive(size, true, drive.driveSpeed(), drive.engageSpeed(), drive);
  }

  /**
   * Builds a drive whose speeds may be missing or implausible.
   *
   * @param size its size, or {@code null}
   * @param selectable whether a new reference may take it
   * @param driveSpeed its drive speed in m/s, or {@code null}
   * @param engageSpeed its engage speed in m/s, or {@code null}
   * @param others gives the other values
   * @return the facts of a fresh item
   */
  static QuantumDriveFacts drive(
      @Nullable Integer size,
      boolean selectable,
      @Nullable Double driveSpeed,
      @Nullable Double engageSpeed,
      QuantumDrive others) {
    return new QuantumDriveFacts(
        UUID.randomUUID(),
        "UNDEFINED",
        size,
        selectable,
        driveSpeed,
        engageSpeed,
        others.stageOneAcceleration(),
        others.stageTwoAcceleration(),
        others.spoolUpSeconds(),
        others.cooldownSeconds());
  }
}
