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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * What a leg is flown with.
 *
 * @param drives the drive of each ship that flies it, or none to leave the time out
 */
public record TravelConditions(@NotNull @Unmodifiable List<QuantumDrive> drives) {

  /** No ship, so a leg has a distance and no time. */
  public static final TravelConditions WITHOUT_SHIP = new TravelConditions(List.of());

  /** Copies the list. */
  public TravelConditions {
    drives = List.copyOf(drives);
  }
}
