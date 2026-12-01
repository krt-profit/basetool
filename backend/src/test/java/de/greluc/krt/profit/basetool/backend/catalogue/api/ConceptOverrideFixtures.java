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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

/**
 * Gives an unsaved ship type a concept-ship override in memory, for tests outside {@code
 * catalogue.api}; a saved row takes its override only through {@link
 * ShipTypeRepository#changeConceptOverrideIfVersionMatches}.
 */
public final class ConceptOverrideFixtures {

  /** Non-instantiable static-helper holder. */
  private ConceptOverrideFixtures() {}

  /**
   * Sets the override of an in-memory ship type.
   *
   * @param shipType the unsaved ship type to change
   * @param override the concept-ship override it gets
   * @return {@code shipType}
   */
  @Contract("_, _ -> param1")
  @NotNull
  public static ShipType withOverride(
      @NotNull ShipType shipType, @NotNull ConceptOverride override) {
    shipType.setConceptOverride(override);
    return shipType;
  }
}
