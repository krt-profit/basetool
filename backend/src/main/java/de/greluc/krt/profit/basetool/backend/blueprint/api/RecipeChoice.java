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

import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The rule for the recipe a crafted part is calculated and shown with (REQ-LOADOUT-007). Saving a
 * loadout differs in one point: there the only recipe takes the place of a named one that is gone.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RecipeChoice {

  /**
   * Picks the recipe a part was crafted by. A named recipe that is gone is never replaced.
   *
   * @param named the P4K GUID of the recipe the part names, or {@code null}
   * @param options the recipes that craft the part
   * @param guidOf reads the P4K GUID of a recipe
   * @param <R> how the caller holds a recipe
   * @return the named recipe, the only one when none is named, or {@code null}
   */
  public static <R> @Nullable R of(
      @Nullable UUID named, @NotNull List<R> options, @NotNull Function<R, @Nullable UUID> guidOf) {
    if (named == null) {
      return options.size() == 1 ? options.getFirst() : null;
    }
    for (R option : options) {
      if (named.equals(guidOf.apply(option))) {
        return option;
      }
    }
    return null;
  }
}
