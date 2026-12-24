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

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The quantum drives a member can choose for a ship type (REQ-TRADE-019).
 *
 * @param fitKnown whether the drives are known to fit; else every drive is offered unchecked
 * @param drives the drives by size and name
 */
public record MeasuringDrivesDto(
    boolean fitKnown, @NotNull @Unmodifiable List<OfferedDrive> drives) {

  /**
   * A quantum drive.
   *
   * @param id its item
   * @param name its English name
   * @param nameDe its German name, or {@code null}
   * @param size its size, or {@code null} when the game files name none
   * @param factory whether the ship type leaves the factory with it
   */
  public record OfferedDrive(
      @NotNull UUID id,
      @NotNull String name,
      @Nullable String nameDe,
      @Nullable Integer size,
      boolean factory) {}
}
