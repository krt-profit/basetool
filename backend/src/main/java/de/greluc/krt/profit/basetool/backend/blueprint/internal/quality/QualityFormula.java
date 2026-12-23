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
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Values by crafting quality as p4kx formula version 1 defines them (REQ-INV-074, ADR-0464): the
 * modifiers of every active recipe position are evaluated at that position's quality and combined
 * per target, factors by summing their changes and summands by summing their rounded values.
 */
public final class QualityFormula {

  /** The formula contract version this class implements. */
  public static final int FORMULA_VERSION = 1;

  /** The quality of an active position no entry names. */
  public static final int DEFAULT_QUALITY = 500;

  /** The lowest quality. */
  public static final int MIN_QUALITY = 0;

  /** The highest quality. */
  public static final int MAX_QUALITY = 1000;

  private QualityFormula() {}

  /**
   * Evaluates a recipe at the chosen qualities. Every entry must be an integer quality from 0
   * through 1000 for a distinct active position; an active position without one takes {@link
   * #DEFAULT_QUALITY}, which is evaluated like any other.
   *
   * @param recipe the tier with its branch chosen
   * @param qualities the chosen qualities
   * @return the rejection of the qualities, or the adjustment per target
   */
  @NotNull
  public static QualityEvaluation evaluate(
      @NotNull QualityRecipe recipe, @NotNull List<QualityEntry> qualities) {
    Map<BlueprintRecipePosition, Integer> chosen = new HashMap<>();
    for (QualityEntry entry : qualities) {
      QualityRejection rejection = rejection(recipe, chosen, entry);
      if (rejection != null) {
        return new QualityEvaluation.Rejected(rejection);
      }
      chosen.put(entry.position(), (int) entry.quality());
    }
    Map<String, List<QualityContribution>> byTarget = new LinkedHashMap<>();
    for (QualityContribution contribution : recipe.contributions()) {
      byTarget.computeIfAbsent(contribution.target(), _ -> new ArrayList<>()).add(contribution);
    }
    Map<String, QualityAdjustment> adjustments = new HashMap<>();
    byTarget.forEach(
        (target, contributions) -> adjustments.put(target, adjust(contributions, chosen)));
    for (String target : recipe.unresolvedTargets()) {
      adjustments.put(target, new QualityAdjustment.Unavailable(QualityState.SELECTION_REQUIRED));
    }
    return new QualityEvaluation.Evaluated(adjustments);
  }

  /**
   * Checks one quality entry against the recipe and the entries before it.
   *
   * @param recipe the recipe
   * @param chosen the entries accepted so far
   * @param entry the entry
   * @return the rejection, or {@code null} when the entry is accepted
   */
  @Nullable
  private static QualityRejection rejection(
      @NotNull QualityRecipe recipe,
      @NotNull Map<BlueprintRecipePosition, Integer> chosen,
      @NotNull QualityEntry entry) {
    double quality = entry.quality();
    if (quality != Math.rint(quality) || quality < MIN_QUALITY || quality > MAX_QUALITY) {
      return QualityRejection.INVALID_QUALITY;
    }
    if (chosen.containsKey(entry.position())) {
      return QualityRejection.DUPLICATE_SLOT;
    }
    return recipe.activePositions().contains(entry.position())
        ? null
        : QualityRejection.UNKNOWN_SLOT;
  }

  /**
   * Combines the modifiers of one target in their order.
   *
   * @param contributions the target's modifiers, at least one
   * @param chosen the qualities by position
   * @return the adjustment
   */
  @NotNull
  private static QualityAdjustment adjust(
      @NotNull List<QualityContribution> contributions,
      @NotNull Map<BlueprintRecipePosition, Integer> chosen) {
    QualityContribution first = contributions.getFirst();
    for (QualityContribution contribution : contributions) {
      if (contribution.valueKind() != first.valueKind()
          || !contribution.propertyId().equals(first.propertyId())) {
        return new QualityAdjustment.Unavailable(QualityState.UNSUPPORTED_OVERLAP);
      }
    }
    List<Double> values = new ArrayList<>(contributions.size());
    for (QualityContribution contribution : contributions) {
      Double value =
          contribution
              .curve()
              .valueAt(chosen.getOrDefault(contribution.position(), DEFAULT_QUALITY));
      if (value == null) {
        return new QualityAdjustment.Unavailable(QualityState.UNSUPPORTED_RANGE);
      }
      if (!Double.isFinite(value)) {
        return new QualityAdjustment.Unavailable(QualityState.UNSUPPORTED_NUMERIC);
      }
      values.add(value);
    }
    return switch (first.valueKind()) {
      case MULTIPLIER -> factor(values);
      case ADDITIVE -> summand(values);
    };
  }

  /**
   * Starts at 1 and adds every factor's change.
   *
   * @param values the factors in order
   * @return the combined factor
   */
  @NotNull
  private static QualityAdjustment factor(@NotNull List<Double> values) {
    double factor = 1.0d;
    for (double value : values) {
      factor += value - 1.0d;
    }
    return Double.isFinite(factor)
        ? new QualityAdjustment.Factor(factor)
        : new QualityAdjustment.Unavailable(QualityState.UNSUPPORTED_NUMERIC);
  }

  /**
   * Rounds every summand to the nearest integer, ties to even, and sums them exactly.
   *
   * @param values the summands in order
   * @return the sum, or {@link QualityState#UNSUPPORTED_NUMERIC} when it is no exact binary64
   */
  @NotNull
  private static QualityAdjustment summand(@NotNull List<Double> values) {
    BigInteger sum = BigInteger.ZERO;
    for (double value : values) {
      sum = sum.add(new BigDecimal(Math.rint(value)).toBigIntegerExact());
    }
    double result = sum.doubleValue();
    return Double.isFinite(result) && new BigDecimal(result).toBigIntegerExact().equals(sum)
        ? new QualityAdjustment.Summand(result)
        : new QualityAdjustment.Unavailable(QualityState.UNSUPPORTED_NUMERIC);
  }
}
