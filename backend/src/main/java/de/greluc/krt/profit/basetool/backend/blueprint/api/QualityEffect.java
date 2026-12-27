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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What the qualities of a crafted part make of its values (REQ-INV-074). */
@FunctionalInterface
public interface QualityEffect {

  /** The effect on a part that was not crafted: every value stays. */
  QualityEffect NONE = (_, base) -> new CraftedValue(base, List.of());

  /**
   * Computes a value at the qualities.
   *
   * @param property the property a recipe names the value by
   * @param base the stored value, or {@code null} when it is not stated
   * @return the value; the base for a property the recipe does not change, none when the base or
   *     the change is unknown
   */
  @NotNull
  CraftedValue valueOf(@NotNull BlueprintStatProperty property, @Nullable Double base);
}
