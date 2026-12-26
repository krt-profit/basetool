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

package de.greluc.krt.profit.basetool.backend.travel.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Which values make a quantum drive the model can compute with (REQ-TRADE-016). */
class QuantumDriveTest {

  @ParameterizedTest
  @CsvSource({
    "100, 100, 1, 1, 1, 1",
    "100, 101, 1, 1, 1, 1",
    "0, 0, 1, 1, 1, 1",
    "100, -1, 1, 1, 1, 1",
    "100, 10, 0, 1, 1, 1",
    "100, 10, 1, 0, 1, 1",
    "100, 10, -1, 1, 1, 1",
    "100, 10, 1, 1, -1, 1",
    "100, 10, 1, 1, 1, -1",
    "Infinity, 10, 1, 1, 1, 1",
    "NaN, 10, 1, 1, 1, 1",
    "100, NaN, 1, 1, 1, 1",
    "100, 10, NaN, 1, 1, 1",
    "100, 10, 1, Infinity, 1, 1",
    "100, 10, 1, 1, NaN, 1",
    "100, 10, 1, 1, 1, Infinity"
  })
  @DisplayName("implausible values make no drive")
  void implausibleValuesMakeNoDrive(
      double speed, double engage, double one, double two, double spool, double cooldown) {
    assertThat(QuantumDrive.isPlausible(speed, engage, one, two, spool, cooldown)).isFalse();
    assertThatIllegalArgumentException()
        .isThrownBy(() -> new QuantumDrive(speed, engage, one, two, spool, cooldown));
  }

  @Test
  @DisplayName("a drive may engage at once and need neither spooling nor cooling")
  void zeroIsPlausibleWhereNothingDividesByIt() {
    assertThat(QuantumDrive.isPlausible(100, 0, 1, 1, 0, 0)).isTrue();
  }
}
