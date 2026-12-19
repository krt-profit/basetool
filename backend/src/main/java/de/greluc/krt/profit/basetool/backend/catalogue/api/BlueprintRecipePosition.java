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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The position of a cost in a blueprint's tier as the P4K catalogue addresses it (REQ-P4K-027): the
 * tier, the root cost and the option indices from there down. Together with the blueprint it is the
 * key a crafting quality belongs to (p4kx formula contract, "Quality key").
 *
 * @param tierIndex the original zero-based index of the tier
 * @param root the cost the position starts at
 * @param rootIndex the zero-based index of an optional root cost, {@code null} for the mandatory
 *     cost
 * @param optionPath the zero-based option indices from the root down, empty at the root itself
 */
@Embeddable
public record BlueprintRecipePosition(
    @Column(name = "recipe_tier_index") @NotNull Integer tierIndex,
    @Column(name = "recipe_root", length = 16) @Enumerated(EnumType.STRING) @NotNull
        BlueprintCostRoot root,
    @Column(name = "recipe_root_index") @Nullable Integer rootIndex,
    @JdbcTypeCode(SqlTypes.ARRAY)
        @Column(name = "recipe_option_path", columnDefinition = "integer[]")
        @NotNull
        @Unmodifiable
        List<Integer> optionPath) {

  /**
   * Copies the option path.
   *
   * @param tierIndex the tier
   * @param root the root cost
   * @param rootIndex the optional cost's index
   * @param optionPath the option indices
   */
  public BlueprintRecipePosition {
    optionPath = List.copyOf(optionPath);
  }
}
