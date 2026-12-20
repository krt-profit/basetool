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

package de.greluc.krt.profit.basetool.backend.blueprint.internal.quality;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

/**
 * A blueprint tier with its branch chosen: what the formula evaluates (REQ-INV-074).
 *
 * @param activePositions the active positions with a modifier context; only these take a quality
 * @param contributions the modifiers of the active positions, in depth-first cost order and
 *     authored modifier order
 * @param unresolvedTargets the targets an unchosen branch could change
 */
public record QualityRecipe(
    @NotNull @Unmodifiable Set<BlueprintRecipePosition> activePositions,
    @NotNull @Unmodifiable List<QualityContribution> contributions,
    @NotNull @Unmodifiable Set<String> unresolvedTargets) {

  /**
   * Copies the collections.
   *
   * @param activePositions the active positions
   * @param contributions the contributions in order
   * @param unresolvedTargets the targets of an unchosen branch
   */
  public QualityRecipe {
    activePositions = Set.copyOf(activePositions);
    contributions = List.copyOf(contributions);
    unresolvedTargets = Set.copyOf(unresolvedTargets);
  }
}
