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

package de.greluc.krt.profit.basetool.backend.starmap.web;

import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasurementBudgetConfig;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasurementRequest;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasurementResponse;
import de.greluc.krt.profit.basetool.backend.starmap.internal.measure.MeasurementService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Measuring on the starmap, open to every signed-in member (REQ-MAP-007). */
@RestController
@RequestMapping(MeasurementBudgetConfig.MEASUREMENTS_PATH)
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class MeasurementController {

  private final MeasurementService measurements;

  /**
   * Measures the way over a chain of points. It stores nothing.
   *
   * @param request the points, the ship and what is avoided
   * @return the sections and the total
   */
  @PostMapping
  public MeasurementResponse measure(@Valid @RequestBody MeasurementRequest request) {
    return measurements.measure(request);
  }
}
