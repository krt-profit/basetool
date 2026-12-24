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

package de.greluc.krt.profit.basetool.backend.starmap.internal.measure;

import java.util.Locale;
import org.jetbrains.annotations.NotNull;

/** How a measurement ended, as {@code basetool_starmap_measurements_total} counts it. */
enum MeasurementOutcome {

  /** Every value is known and none is an estimate. */
  COMPLETE,

  /** Every value is known and at least one is an estimate. */
  ESTIMATED,

  /** A distance is unknown, or a ship was given and a time that could be known is. */
  UNKNOWN,

  /** A section cannot be flown. */
  UNREACHABLE,

  /** The calculation broke off with an error. */
  FAILED;

  /** The {@code outcome} label. */
  private final String label = name().toLowerCase(Locale.ROOT);

  /**
   * Returns the metric label.
   *
   * @return the {@code outcome} label
   */
  @NotNull
  String label() {
    return label;
  }

  /**
   * Judges an answer by its worst section.
   *
   * @param answer the answer
   * @param timed whether the member gave a ship
   * @return the outcome
   */
  @NotNull
  static MeasurementOutcome of(@NotNull MeasurementResponse answer, boolean timed) {
    if (answer.sections().stream()
        .anyMatch(section -> section.status() == MeasuredSectionStatus.UNREACHABLE)) {
      return UNREACHABLE;
    }
    if (answer.metres() == null
        || (timed && answer.sections().stream().anyMatch(MeasurementOutcome::lacksTime))) {
      return UNKNOWN;
    }
    return answer.distanceEstimated() || answer.timeEstimated() ? ESTIMATED : COMPLETE;
  }

  private static boolean lacksTime(@NotNull MeasuredSectionDto section) {
    return section.seconds() == null && section.untimed() == null;
  }
}
