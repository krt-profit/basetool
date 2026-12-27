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

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityRejection;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityState;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/** The result of evaluating a recipe at the chosen qualities (REQ-INV-074). */
public sealed interface QualityEvaluation {

  /**
   * The qualities were refused; no crafted value exists.
   *
   * @param rejection why
   */
  record Rejected(@NotNull QualityRejection rejection) implements QualityEvaluation {}

  /**
   * The adjustment of every target a modifier names or an unchosen branch could change.
   *
   * @param adjustments the adjustments by target
   */
  record Evaluated(@NotNull @Unmodifiable Map<String, QualityAdjustment> adjustments)
      implements QualityEvaluation {

    /**
     * Copies the adjustments.
     *
     * @param adjustments the adjustments by target
     */
    public Evaluated {
      adjustments = Map.copyOf(adjustments);
    }

    /**
     * Computes a target's value from its base. A target no modifier names keeps its base; an
     * unstated base yields no value, and one that is not finite is refused.
     *
     * @param target the target
     * @param base the target's base value, or {@code null} when unstated
     * @return the value with its state
     */
    @NotNull
    public TargetValue valueOf(@NotNull String target, @Nullable Double base) {
      if (base == null) {
        return new TargetValue(QualityState.MISSING_INPUT, null);
      }
      if (!Double.isFinite(base)) {
        return new TargetValue(QualityState.UNSUPPORTED_NUMERIC, null);
      }
      QualityAdjustment adjustment = adjustments.get(target);
      return adjustment == null
          ? new TargetValue(QualityState.UNCHANGED, base)
          : adjustment.applyTo(base);
    }
  }
}
