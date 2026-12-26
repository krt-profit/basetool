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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.AcceptedItemTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDriveFacts;
import de.greluc.krt.profit.basetool.backend.catalogue.api.QuantumDrivePort;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** p4kx's advisory fit rule for a quantum drive (REQ-TRADE-019). */
class DrivePortFitTest {

  @ParameterizedTest
  @CsvSource({
    "QuantumDrive, Medium, true",
    "quantumdrive, Medium, true",
    "QuantumDrive.Medium, medium, true",
    "QuantumDrive.Medium, UNDEFINED, true",
    "QuantumDrive.Medium, , true",
    "QuantumDrive.Medium, Small, false",
    "JumpDrive, Medium, false"
  })
  @DisplayName("type and subtype match ignoring case, and no subtype fits any")
  void theTypeDecides(String entry, @Nullable String subType, boolean fits) {
    assertThat(DrivePortFit.fits(drive(subType, 2), port(entry, 2, 2))).isEqualTo(fits);
  }

  @ParameterizedTest
  @CsvSource({
    "1, 2, 3, false",
    "2, 2, 3, true",
    "3, 2, 3, true",
    "4, 2, 3, false",
    "0, 2, 3, true",
    ", 2, 3, true",
    "4, 2, 0, true",
    "1, 2, 0, false",
    "4, , , true"
  })
  @DisplayName("the size lies within the port's range, size 0 fits and a maximum of 0 is none")
  void theSizeDecides(
      @Nullable Integer size, @Nullable Integer min, @Nullable Integer max, boolean fits) {
    assertThat(DrivePortFit.fits(drive(null, size), port("QuantumDrive", min, max)))
        .isEqualTo(fits);
  }

  @Test
  @DisplayName("the factory drive always fits, and a missing port takes nothing else")
  void theFactoryDriveAlwaysFits() {
    QuantumDriveFacts drive = drive("Large", 9);
    QuantumDrivePort port =
        new QuantumDrivePort(
            new AcceptedItemTypes(List.of("QuantumDrive.Small")), 1, 1, drive.gameItemId());

    assertThat(DrivePortFit.fits(drive, port)).isTrue();
    assertThat(DrivePortFit.fits(drive, QuantumDrivePort.NONE)).isFalse();
  }

  private static QuantumDriveFacts drive(@Nullable String subType, @Nullable Integer size) {
    return new QuantumDriveFacts(
        UUID.randomUUID(), subType, size, true, null, null, null, null, null, null);
  }

  private static QuantumDrivePort port(
      String entry, @Nullable Integer minSize, @Nullable Integer maxSize) {
    return new QuantumDrivePort(
        new AcceptedItemTypes(List.of(entry)), minSize, maxSize, UUID.randomUUID());
  }
}
