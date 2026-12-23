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

import de.greluc.krt.profit.basetool.backend.travel.api.PathSection;
import de.greluc.krt.profit.basetool.backend.travel.api.QuantumDrive;
import java.util.List;
import org.jetbrains.annotations.NotNull;

/**
 * Times the way along a leg's path: the jumps with their overheads (REQ-TRADE-011).
 *
 * @param alignmentSeconds the allowance per jump for alignment and calibration, in seconds
 */
public record TravelTimes(double alignmentSeconds) {

  /**
   * Computes a ship's travel time.
   *
   * @param sections the sections of the path in flying order
   * @param drive the ship's drive
   * @return the time in seconds
   */
  public double seconds(@NotNull List<PathSection> sections, @NotNull QuantumDrive drive) {
    QuantumTravelModel model = new QuantumTravelModel(drive);
    double seconds = 0;
    boolean first = true;
    for (PathSection section : sections) {
      double flight =
          switch (section) {
            case PathSection.Jump(double metres) -> model.seconds(metres);
            case PathSection.Arc(double metres) -> model.seconds(metres);
          };
      seconds += overhead(drive, first) + flight;
      first = false;
    }
    return seconds;
  }

  private double overhead(@NotNull QuantumDrive drive, boolean first) {
    double drivePreparation =
        first ? drive.spoolUpSeconds() : Math.max(drive.cooldownSeconds(), drive.spoolUpSeconds());
    return drivePreparation + alignmentSeconds;
  }
}
