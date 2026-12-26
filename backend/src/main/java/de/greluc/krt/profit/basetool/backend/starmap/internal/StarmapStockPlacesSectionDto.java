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

package de.greluc.krt.profit.basetool.backend.starmap.internal;

import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockCount;
import de.greluc.krt.profit.basetool.backend.starmap.api.MapStockSection;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The places of one stock source.
 *
 * @param section the source
 * @param places the places with their number of entries
 */
public record StarmapStockPlacesSectionDto(
    @NotNull MapStockSection section, @NotNull @Unmodifiable List<MapStockCount> places) {

  /** Copies the list. */
  public StarmapStockPlacesSectionDto {
    places = List.copyOf(places);
  }
}
