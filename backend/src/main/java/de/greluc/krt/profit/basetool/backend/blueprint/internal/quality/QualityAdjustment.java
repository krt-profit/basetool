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

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityState;
import org.jetbrains.annotations.NotNull;

/** What the modifiers of one target do to its base value (REQ-INV-074). */
public sealed interface QualityAdjustment {

  /**
   * Applies the adjustment to a base value.
   *
   * @param base the target's base value
   * @return the value with its state
   */
  @NotNull
  TargetValue applyTo(double base);

  /**
   * The combined factor of {@code MULTIPLIER} modifiers.
   *
   * @param factor one plus the sum of every factor's change
   */
  record Factor(double factor) implements QualityAdjustment {

    /**
     * Multiplies the base by the factor once.
     *
     * @param base the base value
     * @return the adjusted value, or {@link QualityState#INVALID_TARGET_VALUE} when not finite
     */
    @Override
    @NotNull
    public TargetValue applyTo(double base) {
      return adjusted(base * factor);
    }
  }

  /**
   * The exact sum of the rounded summands of {@code ADDITIVE} modifiers.
   *
   * @param sum the sum, exactly representable in binary64
   */
  record Summand(double sum) implements QualityAdjustment {

    /**
     * Adds the sum to the base once.
     *
     * @param base the base value
     * @return the adjusted value, or {@link QualityState#INVALID_TARGET_VALUE} when not finite
     */
    @Override
    @NotNull
    public TargetValue applyTo(double base) {
      return adjusted(base + sum);
    }
  }

  /**
   * The modifiers cannot be evaluated.
   *
   * @param state why
   */
  record Unavailable(@NotNull QualityState state) implements QualityAdjustment {

    /**
     * Returns the state without a value.
     *
     * @param base the base value, unused
     * @return the state without a value
     */
    @Override
    @NotNull
    public TargetValue applyTo(double base) {
      return new TargetValue(state, null);
    }
  }

  /**
   * Wraps an adjusted value.
   *
   * @param value the computed value
   * @return {@link QualityState#ADJUSTED} with the value, or {@link
   *     QualityState#INVALID_TARGET_VALUE} when it is not finite
   */
  @NotNull
  private static TargetValue adjusted(double value) {
    return Double.isFinite(value)
        ? new TargetValue(QualityState.ADJUSTED, value)
        : new TargetValue(QualityState.INVALID_TARGET_VALUE, null);
  }
}
