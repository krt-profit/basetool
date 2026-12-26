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

/** How long one drive needs for the jumps of a leg, overheads included (REQ-TRADE-011). */
public final class JumpPace {

  private final QuantumTravelModel model;
  private final double firstOverhead;
  private final double furtherOverhead;

  /**
   * Prepares the pace of a drive.
   *
   * @param drive the drive
   * @param alignmentSeconds the allowance per jump for alignment and calibration, in seconds
   */
  JumpPace(@NotNull QuantumDrive drive, double alignmentSeconds) {
    model = new QuantumTravelModel(drive);
    firstOverhead = drive.spoolUpSeconds() + alignmentSeconds;
    furtherOverhead = Math.max(drive.cooldownSeconds(), drive.spoolUpSeconds()) + alignmentSeconds;
  }

  /**
   * Times a jump that follows another one of the same leg.
   *
   * @param metres its length in metres
   * @return the time in seconds
   */
  public double furtherJumpSeconds(double metres) {
    return furtherOverhead + model.seconds(metres);
  }

  /**
   * Tells what the first jump of a leg takes more than a further one of its length.
   *
   * @return the difference in seconds, zero or less
   */
  public double firstJumpSurcharge() {
    return firstOverhead - furtherOverhead;
  }
}
