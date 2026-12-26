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

package de.greluc.krt.profit.basetool.backend.blueprint.api;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A value at the qualities of a crafted part.
 *
 * @param value the value, or {@code null} when it is unknown
 * @param assumptions the assumptions it rests on, empty when it is evidenced (REQ-LCALC-001)
 */
public record CraftedValue(
    @Nullable Double value, @NotNull @Unmodifiable List<ValueAssumption> assumptions) {

  /**
   * Copies the assumptions.
   *
   * @param value the value
   * @param assumptions the assumptions
   */
  public CraftedValue {
    assumptions = List.copyOf(assumptions);
  }
}
