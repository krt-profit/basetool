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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.RsiProductionStatus;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/** The production stages a pledge-dataset entry names (REQ-P4K-085), with their wire values. */
@RequiredArgsConstructor
public enum P4kPledgeProductionStatus implements P4kClosedSet {

  /** {@code in-concept}. */
  IN_CONCEPT("in-concept", RsiProductionStatus.IN_CONCEPT),

  /** {@code in-production}. */
  IN_PRODUCTION("in-production", RsiProductionStatus.IN_PRODUCTION);

  /** The value as the catalogue writes it. */
  @NotNull private final String wireValue;

  /** The stage a ship type stores for it. */
  @Getter @NotNull private final RsiProductionStatus stage;

  /**
   * Returns the value as the catalogue writes it.
   *
   * @return the wire value
   */
  @NotNull
  @Override
  public String wireValue() {
    return wireValue;
  }
}
