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

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * Where the caller has stock (REQ-MAP-021, REQ-MAP-023).
 *
 * @param sections the sources with at least one place, in the order of the tab <em>Bestand</em>
 */
public record StarmapStockPlacesDto(
    @NotNull @Unmodifiable List<StarmapStockPlacesSectionDto> sections) {

  /** Copies the list. */
  public StarmapStockPlacesDto {
    sections = List.copyOf(sections);
  }
}
