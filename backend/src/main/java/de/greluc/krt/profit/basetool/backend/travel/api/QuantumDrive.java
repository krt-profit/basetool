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

/**
 * The values of a quantum drive the travel time follows from (REQ-TRADE-011).
 *
 * @param driveSpeed the cruise speed in m/s
 * @param engageSpeed the speed in m/s at which the second acceleration stage begins
 * @param stageOneAcceleration the constant acceleration of the first stage in m/s²
 * @param stageTwoAcceleration the acceleration in m/s² the second stage reaches at cruise speed
 * @param spoolUpSeconds how long the drive spools before a jump, in seconds
 * @param cooldownSeconds how long the drive cools down after a jump, in seconds
 */
public record QuantumDrive(
    double driveSpeed,
    double engageSpeed,
    double stageOneAcceleration,
    double stageTwoAcceleration,
    double spoolUpSeconds,
    double cooldownSeconds) {

  /**
   * Checks the values.
   *
   * @throws IllegalArgumentException when they are not {@linkplain #isPlausible plausible}
   */
  public QuantumDrive {
    if (!isPlausible(
        driveSpeed,
        engageSpeed,
        stageOneAcceleration,
        stageTwoAcceleration,
        spoolUpSeconds,
        cooldownSeconds)) {
      throw new IllegalArgumentException("Implausible quantum drive values");
    }
  }

  /**
   * Whether the travel-time model can compute with some values (REQ-TRADE-016): all finite, both
   * accelerations above zero, the engage speed below the drive speed and nothing negative.
   *
   * @param driveSpeed the cruise speed in m/s
   * @param engageSpeed the engage speed in m/s
   * @param stageOneAcceleration the first stage's acceleration in m/s²
   * @param stageTwoAcceleration the second stage's acceleration in m/s²
   * @param spoolUpSeconds the spool-up time in seconds
   * @param cooldownSeconds the cooldown in seconds
   * @return {@code true} when they make a drive
   */
  public static boolean isPlausible(
      double driveSpeed,
      double engageSpeed,
      double stageOneAcceleration,
      double stageTwoAcceleration,
      double spoolUpSeconds,
      double cooldownSeconds) {
    return Double.isFinite(driveSpeed)
        && engageSpeed >= 0
        && engageSpeed < driveSpeed
        && isFiniteAboveZero(stageOneAcceleration)
        && isFiniteAboveZero(stageTwoAcceleration)
        && spoolUpSeconds >= 0
        && Double.isFinite(spoolUpSeconds)
        && cooldownSeconds >= 0
        && Double.isFinite(cooldownSeconds);
  }

  private static boolean isFiniteAboveZero(double value) {
    return value > 0 && Double.isFinite(value);
  }
}
