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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;

/**
 * Reports, at the end of a P4K run, every concept-ship override that contradicts the sources as the
 * run leaves them (REQ-P4K-081), in name order.
 */
@Component
@RequiredArgsConstructor
class P4kConceptOverrideCheck {

  private final ShipTypeRepository shipTypeRepository;

  /**
   * Adds a report row for each contradicting override.
   *
   * @param report the run's report
   */
  void report(@NotNull P4kImportReport report) {
    shipTypeRepository.findWithForcedConceptOverride().stream()
        .filter(ConceptShips::contradictsSources)
        .forEach(report::conceptOverrideContradicted);
  }
}
