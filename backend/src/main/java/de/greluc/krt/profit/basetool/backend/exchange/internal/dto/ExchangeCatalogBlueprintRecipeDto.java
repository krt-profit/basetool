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
 * The recipe of a blueprint row, in the shape of {@code
 * catalog-blueprints.schema.json#/$defs/recipe} (REQ-CATX-018).
 *
 * @param requiredGroupCount how many mandatory groups one craft fills, {@code null} for all
 * @param modifiers the recipe-wide modifiers, in recipe order
 * @param groups the requirement groups, in recipe order
 */
public record ExchangeCatalogBlueprintRecipeDto(
    @Nullable Integer requiredGroupCount,
    @NotNull @Unmodifiable List<ExchangeCatalogBlueprintModifierDto> modifiers,
    @NotNull @Unmodifiable List<ExchangeCatalogBlueprintGroupDto> groups) {

  /** Copies the lists. */
  public ExchangeCatalogBlueprintRecipeDto {
    modifiers = List.copyOf(modifiers);
    groups = List.copyOf(groups);
  }
}
