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

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * RSI's production stage of a ship type the pledge dataset of p4kx lists (REQ-P4K-086); the earlier
 * stage comes first.
 */
public enum RsiProductionStatus {

  /** RSI shows the ship as a concept. */
  IN_CONCEPT,

  /** RSI shows the ship as in production. */
  IN_PRODUCTION;

  /**
   * Returns the earlier of two stages.
   *
   * @param other the other stage, or {@code null}
   * @return this stage, or the other one when it is earlier
   */
  @NotNull
  public RsiProductionStatus earlier(@Nullable RsiProductionStatus other) {
    return other != null && other.compareTo(this) < 0 ? other : this;
  }

  /**
   * Returns the status a concept ship of this stage carries.
   *
   * @return {@link ShipTypeStatus#IN_CONCEPT} or {@link ShipTypeStatus#IN_PRODUCTION}
   */
  @NotNull
  public ShipTypeStatus typeStatus() {
    return switch (this) {
      case IN_CONCEPT -> ShipTypeStatus.IN_CONCEPT;
      case IN_PRODUCTION -> ShipTypeStatus.IN_PRODUCTION;
    };
  }
}
