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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

/** Meter names and labels owned by the starmap (REQ-OBS-029). */
public final class StarmapMetricNames {

  /**
   * Counter {@code basetool_starmap_measurements_total{outcome}}: every measurement by its outcome
   * (REQ-MAP-007).
   */
  public static final String MEASUREMENTS = "basetool.starmap.measurements";

  /**
   * Timer {@code basetool_starmap_measurement_duration_seconds}: how long a measurement takes
   * (REQ-MAP-007).
   */
  public static final String MEASUREMENT_DURATION = "basetool.starmap.measurement.duration";

  /** Rate-limit bucket label: the budget of the measurements of one account (REQ-SEC-033). */
  public static final String BUCKET_SUBJECT_MEASURE = "subject_measure";

  /** Prevents instantiation of the meter name holder. */
  private StarmapMetricNames() {}
}
