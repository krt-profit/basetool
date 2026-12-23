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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import de.greluc.krt.profit.basetool.frontend.kernel.model.LocationReferenceDto;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a list's location filter shows: the places on offer and the chosen one (REQ-HANGAR-045,
 * REQ-INV-076, REQ-REFINERY-031).
 *
 * @param selected the chosen place, or {@code null} for every place
 * @param options the places on offer, by name
 */
public record LocationFilterView(
    @Nullable UUID selected, @NotNull List<LocationReferenceDto> options) {

  /** The model attribute the filter's template fragments are handed. */
  public static final String MODEL_ATTRIBUTE = "locationFilter";

  /**
   * Tells whether the chosen place is missing from the offer, as for a followed link or a place
   * whose last entry left the list; the control then shows it without a name.
   *
   * @return {@code true} when a place is chosen that the offer does not hold
   */
  public boolean selectedUnlisted() {
    return selected != null
        && options.stream().map(LocationReferenceDto::id).noneMatch(selected::equals);
  }
}
