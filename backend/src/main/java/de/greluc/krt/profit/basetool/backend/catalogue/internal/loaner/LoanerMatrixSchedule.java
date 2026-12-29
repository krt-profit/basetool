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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.AttemptSchedule;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Places the loaner matrix read from the last stored read attempt, "read now" included
 * (REQ-HANGAR-024).
 */
@Component
public class LoanerMatrixSchedule extends AttemptSchedule {

  /**
   * Takes the interval and the spread of the read.
   *
   * @param properties the {@code krt.loaner-matrix.*} settings
   */
  public LoanerMatrixSchedule(@NotNull LoanerMatrixProperties properties) {
    super(properties.interval(), properties.spread());
  }
}
