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

import de.greluc.krt.profit.basetool.backend.catalogue.api.LandingPadSize;
import java.util.List;
import lombok.With;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a leg is flown with and what it must not take.
 *
 * @param drives the drive of each ship that flies it, or none to leave the time out
 * @param avoided what the member avoids
 * @param largestShip the size of the largest ship, or {@code null} when it closes no tunnel
 */
public record TravelConditions(
    @NotNull @Unmodifiable List<QuantumDrive> drives,
    @With @NotNull Avoidances avoided,
    @With @Nullable LandingPadSize largestShip) {

  /** No ship, so a leg has a distance and no time, and everything is open. */
  public static final TravelConditions WITHOUT_SHIP = with(List.of());

  /** Copies the list. */
  public TravelConditions {
    drives = List.copyOf(drives);
  }

  /**
   * Describes ships to which everything is open.
   *
   * @param drives the drive of each ship
   * @return the conditions
   */
  @NotNull
  public static TravelConditions with(@NotNull List<QuantumDrive> drives) {
    return new TravelConditions(drives, Avoidances.NONE, null);
  }
}
