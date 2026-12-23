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
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipComponentType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Judges whether a ship type's port takes a quantum drive by p4kx's advisory rule (REQ-TRADE-019).
 * Tags play no part, and the factory drive always fits.
 */
final class DrivePortFit {

  private DrivePortFit() {}

  /**
   * Judges a drive.
   *
   * @param drive the drive
   * @param port the port
   * @return {@code true} when the port takes the drive's type, subtype and size
   */
  static boolean fits(@NotNull QuantumDriveFacts drive, @NotNull QuantumDrivePort port) {
    return drive.gameItemId().equals(port.factoryDriveId())
        || (port.types().take(ShipComponentType.QUANTUM_DRIVE.getWikiType(), drive.subType())
            && sizeFits(drive.size(), port));
  }

  /** An unknown size and the size 0 are not held against the drive. */
  private static boolean sizeFits(@Nullable Integer size, @NotNull QuantumDrivePort port) {
    if (size == null || size == 0) {
      return true;
    }
    Integer largest = largestSize(port);
    return (port.minSize() == null || size >= port.minSize())
        && (largest == null || size <= largest);
  }

  /**
   * Returns the largest drive a port takes.
   *
   * @param port the port
   * @return the size, or {@code null} without a limit, which a maximum of 0 means too
   */
  @Nullable
  static Integer largestSize(@NotNull QuantumDrivePort port) {
    Integer size = port.maxSize();
    return size == null || size == 0 ? null : size;
  }
}
