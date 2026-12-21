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

package de.greluc.krt.profit.basetool.backend.exchange.internal.dto;

import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * One requirement group of a blueprint's recipe, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/group} (REQ-CATX-018).
 *
 * @param key the group's key, e.g. {@code CASING}, or {@code null}
 * @param optional whether the group is an optional cost
 * @param requiredCount how many of its ingredients a craft fills, or {@code null}
 * @param modifiers its modifiers, in recipe order
 * @param ingredients its ingredients, in recipe order
 */
public record ExchangeCatalogBlueprintGroupDto(
    @Nullable String key,
    boolean optional,
    @Nullable Integer requiredCount,
    @NotNull @Unmodifiable List<ExchangeCatalogBlueprintModifierDto> modifiers,
    @NotNull @Unmodifiable List<ExchangeCatalogBlueprintIngredientDto> ingredients) {

  /** Copies the lists. */
  public ExchangeCatalogBlueprintGroupDto {
    modifiers = List.copyOf(modifiers);
    ingredients = List.copyOf(ingredients);
  }
}
