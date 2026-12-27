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

package de.greluc.krt.profit.basetool.backend.travel.api;

import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** What is known of the quantum drive a ship flies with. */
public sealed interface ShipDrive {

  /**
   * A drive the travel time can be computed with.
   *
   * @param values its values
   * @param gameItemId the drive's item, or {@code null} when the catalogue names none
   * @param source where the drive comes from
   * @param crafted whether crafting changed its speed
   * @param estimates why the values are an estimate, empty when they are the drive's own
   * @param gameVersion the game version of the drive data, or {@code null} when nothing states it
   */
  record Known(
      @NotNull QuantumDrive values,
      @Nullable UUID gameItemId,
      @NotNull DriveSource source,
      boolean crafted,
      @NotNull @Unmodifiable Set<DriveEstimate> estimates,
      @Nullable String gameVersion)
      implements ShipDrive {

    /** Copies the set. */
    public Known {
      estimates = Set.copyOf(estimates);
    }
  }

  /** Nothing tells the ship's drive, so its travel time stays unknown until one is chosen. */
  record Unknown() implements ShipDrive {}

  /**
   * The chosen drive cannot be used.
   *
   * @param refusal why
   */
  record Refused(@NotNull DriveRefusal refusal) implements ShipDrive {}
}
