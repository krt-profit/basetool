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

import de.greluc.krt.profit.basetool.backend.platform.api.SubjectBudget;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapMetricNames;
import de.greluc.krt.profit.basetool.backend.starmap.internal.StarmapProperties;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

/** Gives measuring a request budget of its own (REQ-MAP-007, REQ-SEC-033). */
@Configuration(proxyBeanMethods = false)
public class MeasurementBudgetConfig {

  /** The path a measurement is sent to. */
  public static final String MEASUREMENTS_PATH = "/api/v1/starmap/measurements";

  /**
   * Creates the budget.
   *
   * @param properties holds the measurements per minute
   * @return the budget of one member
   */
  @NotNull
  @Bean
  SubjectBudget measurementBudget(@NotNull StarmapProperties properties) {
    return SubjectBudget.perMinute(
        StarmapMetricNames.BUCKET_SUBJECT_MEASURE,
        HttpMethod.POST,
        MEASUREMENTS_PATH,
        properties.measure().budget());
  }
}
