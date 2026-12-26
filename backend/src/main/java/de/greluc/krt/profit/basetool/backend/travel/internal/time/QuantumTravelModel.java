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

import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import org.jetbrains.annotations.NotNull;

/**
 * The two-stage model of one quantum jump (REQ-TRADE-011, ADR-0471): a constant acceleration up to
 * the engage speed, an acceleration that changes linearly with time until the drive speed is
 * reached, cruise, and the mirrored deceleration.
 */
final class QuantumTravelModel {

  /** Halvings after which the turning time of a short jump is exact to a double's precision. */
  private static final int BISECTIONS = 60;

  private final double stageOneAcceleration;
  private final double engageSpeed;
  private final double driveSpeed;

  /** How fast the acceleration changes in the second stage, in m/s³. */
  private final double jerk;

  /** When the second stage begins, in seconds after the start. */
  private final double stageOneSeconds;

  /** How long both stages take together, in seconds. */
  private final double accelerationSeconds;

  /**
   * Prepares the model of a drive.
   *
   * @param drive the drive
   */
  QuantumTravelModel(@NotNull QuantumDrive drive) {
    stageOneAcceleration = drive.stageOneAcceleration();
    engageSpeed = drive.engageSpeed();
    driveSpeed = drive.driveSpeed();
    stageOneSeconds = engageSpeed / stageOneAcceleration;
    double stageTwoSeconds =
        2 * (driveSpeed - engageSpeed) / (stageOneAcceleration + drive.stageTwoAcceleration());
    jerk = (drive.stageTwoAcceleration() - stageOneAcceleration) / stageTwoSeconds;
    accelerationSeconds = stageOneSeconds + stageTwoSeconds;
  }

  /**
   * Computes how long the ship is in quantum travel, without spooling and alignment. A jump too
   * short to reach the drive speed turns at half its distance.
   *
   * @param metres the length of the jump in metres
   * @return the time in seconds, zero for no distance
   */
  double seconds(double metres) {
    if (metres <= 0) {
      return 0;
    }
    double accelerationMetres = metresAfter(accelerationSeconds);
    return metres >= 2 * accelerationMetres
        ? 2 * accelerationSeconds + (metres - 2 * accelerationMetres) / driveSpeed
        : 2 * secondsUntil(metres / 2);
  }

  private double secondsUntil(double metres) {
    double low = 0;
    double high = accelerationSeconds;
    for (int i = 0; i < BISECTIONS; i++) {
      double middle = (low + high) / 2;
      if (metresAfter(middle) < metres) {
        low = middle;
      } else {
        high = middle;
      }
    }
    return high;
  }

  /**
   * Computes the distance covered since the start while accelerating.
   *
   * @param seconds the time since the start, at most the acceleration time
   * @return the distance in metres
   */
  private double metresAfter(double seconds) {
    if (seconds <= stageOneSeconds) {
      return stageOneAcceleration * seconds * seconds / 2;
    }
    double stageOneMetres = engageSpeed * stageOneSeconds / 2;
    double s = seconds - stageOneSeconds;
    return stageOneMetres
        + engageSpeed * s
        + stageOneAcceleration * s * s / 2
        + jerk * s * s * s / 6;
  }
}
