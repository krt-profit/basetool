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
 * Times the way along a leg's path: the jumps with their overheads (REQ-TRADE-011) and the jump
 * tunnels (REQ-TRADE-013).
 *
 * @param alignmentSeconds the allowance per jump for alignment and calibration, in seconds
 * @param crossingSeconds what one jump tunnel costs from approach to exit, in seconds
 */
public record TravelTimes(double alignmentSeconds, double crossingSeconds) {

  /**
   * Computes a ship's travel time.
   *
   * @param sections the sections of the path in flying order
   * @param drive the ship's drive
   * @return the time in seconds
   */
  public double seconds(@NotNull List<PathSection> sections, @NotNull QuantumDrive drive) {
    JumpPace pace = paceOf(drive);
    double seconds = 0;
    boolean first = true;
    for (PathSection section : sections) {
      if (section instanceof PathSection.Crossing) {
        seconds += crossingSeconds;
      } else {
        seconds += pace.furtherJumpSeconds(section.metres());
        if (first) {
          seconds += pace.firstJumpSurcharge();
          first = false;
        }
      }
    }
    return seconds;
  }

  /**
   * Prepares how long a drive needs for a jump.
   *
   * @param drive the drive
   * @return its pace, overheads included
   */
  @NotNull
  public JumpPace paceOf(@NotNull QuantumDrive drive) {
    return new JumpPace(drive, alignmentSeconds);
  }
}
