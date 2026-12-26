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

package de.greluc.krt.profit.basetool.backend.travel.internal.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.travel.TestDrives;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The two-stage model of a jump against the reference times of ADR-0471 (REQ-TRADE-011). */
class QuantumTravelModelTest {

  private static final double GM = 1e9;

  /** The reference times are given in tenths of a second. */
  private static final double TENTH = 0.0501;

  @ParameterizedTest(name = "{0} Gm")
  @CsvSource({
    "1, 17.5, 22.5, 28.1",
    "5, 42.6, 49.6, 62.8",
    "16, 110.8, 88.7, 112.1",
    "40, 259.5, 167.7, 175.4",
    "120, 755.1, 431.3, 332.7"
  })
  @DisplayName("short, medium and long jumps take the reference times")
  void jumpsTakeTheReferenceTimes(double gm, double beacon, double huracan, double ts2) {
    assertThat(seconds(TestDrives.BEACON, gm * GM)).isCloseTo(beacon, within(TENTH));
    assertThat(seconds(TestDrives.HURACAN, gm * GM)).isCloseTo(huracan, within(TENTH));
    assertThat(seconds(TestDrives.TS_2, gm * GM)).isCloseTo(ts2, within(TENTH));
  }

  @Test
  @DisplayName("with equal stages the model is a constant acceleration")
  void equalStagesAreAConstantAcceleration() {
    QuantumDrive drive = new QuantumDrive(100, 50, 10, 10, 0, 0);

    assertThat(seconds(drive, 1_000)).isCloseTo(20, within(1e-9));
    assertThat(seconds(drive, 1_500)).isCloseTo(25, within(1e-9));
    assertThat(seconds(drive, 250)).isCloseTo(10, within(1e-9));
  }

  @Test
  @DisplayName("a drive that engages at once has a second stage only")
  void aDriveMayEngageAtOnce() {
    QuantumDrive drive = new QuantumDrive(100, 0, 10, 10, 0, 0);

    assertThat(seconds(drive, 1_000)).isCloseTo(20, within(1e-9));
  }

  @Test
  @DisplayName("the time grows without a leap where the ship just reaches its drive speed")
  void theTimeIsContinuousAtTheTurn() {
    QuantumDrive drive = new QuantumDrive(100, 50, 10, 20, 0, 0);
    double accelerationSeconds = 5 + 2 * 50 / 30.0;
    double accelerationMetres = 125 + 50 * (10 / 3.0) + 5 * 100 / 9.0 + 3 * 1000 / 27.0 / 6;

    assertThat(seconds(drive, 2 * accelerationMetres))
        .isCloseTo(2 * accelerationSeconds, within(1e-6));
    assertThat(seconds(drive, 2 * accelerationMetres - 1e-6))
        .isCloseTo(2 * accelerationSeconds, within(1e-6));
  }

  @ParameterizedTest
  @ValueSource(doubles = {0, -1})
  @DisplayName("no distance takes no time")
  void noDistanceTakesNoTime(double metres) {
    assertThat(seconds(TestDrives.BEACON, metres)).isZero();
  }

  private static double seconds(QuantumDrive drive, double metres) {
    return new QuantumTravelModel(drive).seconds(metres);
  }
}
