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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityRejection;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityState;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Values by crafting quality per p4kx formula version 1 (REQ-INV-074). */
class QualityFormulaTest {

  private static final String HEALTH = "maxHealth";

  private static final String DAMAGE = "damagePerProjectile";

  private static final String PROPERTY = "GPP_Shield_MaxHealth";

  private static final BlueprintRecipePosition MANDATORY =
      new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of());

  private static final BlueprintRecipePosition OPTIONAL =
      new BlueprintRecipePosition(0, BlueprintCostRoot.OPTIONAL, 1, List.of());

  private static final BlueprintRecipePosition OPTION =
      new BlueprintRecipePosition(0, BlueprintCostRoot.OPTIONAL, 2, List.of(3));

  /** A curve with one value at every quality. */
  @NotNull
  private static QualityCurve flat(double value) {
    return new QualityCurve(false, List.of(), CurveSegment.authored(0.0, 1000.0, value, value));
  }

  /** A linear curve from {@code start} at 0 to {@code end} at 1000. */
  @NotNull
  private static QualityCurve linear(double start, double end) {
    return new QualityCurve(false, List.of(), CurveSegment.authored(0.0, 1000.0, start, end));
  }

  @NotNull
  private static QualityContribution contribution(
      @NotNull BlueprintRecipePosition position,
      @NotNull BlueprintModifierValueKind kind,
      @NotNull QualityCurve curve) {
    return new QualityContribution(position, PROPERTY, HEALTH, kind, curve);
  }

  @NotNull
  private static QualityRecipe recipe(@NotNull QualityContribution... contributions) {
    return new QualityRecipe(Set.of(MANDATORY, OPTIONAL, OPTION), List.of(contributions), Set.of());
  }

  @NotNull
  private static TargetValue health(@NotNull QualityRecipe recipe, double base) {
    QualityEvaluation evaluation = QualityFormula.evaluate(recipe, List.of());
    assertThat(evaluation).isInstanceOf(QualityEvaluation.Evaluated.class);
    return ((QualityEvaluation.Evaluated) evaluation).valueOf(HEALTH, base);
  }

  @Test
  void twoFactorsOf110_combineTo120() {
    QualityRecipe recipe =
        recipe(
            contribution(MANDATORY, BlueprintModifierValueKind.MULTIPLIER, flat(1.1)),
            contribution(OPTIONAL, BlueprintModifierValueKind.MULTIPLIER, flat(1.1)));

    TargetValue value = health(recipe, 100.0);

    assertThat(value.state()).isEqualTo(QualityState.ADJUSTED);
    assertThat(value.value()).isCloseTo(100.0 * (1.0 + 2 * ((double) 1.1f - 1.0)), within(1e-12));
  }

  @ParameterizedTest
  @CsvSource({"0.5, 0", "1.5, 4", "-1.5, -4", "-0.5, 0", "2.5, 4"})
  void twoSummands_roundEachToTheNearestEvenIntegerBeforeSumming(double summand, double sum) {
    QualityRecipe recipe =
        recipe(
            contribution(MANDATORY, BlueprintModifierValueKind.ADDITIVE, flat(summand)),
            contribution(OPTIONAL, BlueprintModifierValueKind.ADDITIVE, flat(summand)));

    assertThat(health(recipe, 40.0)).isEqualTo(new TargetValue(QualityState.ADJUSTED, 40.0 + sum));
  }

  @Test
  void anActivePositionWithoutAQuality_isEvaluatedAt500() {
    QualityRecipe recipe =
        recipe(contribution(MANDATORY, BlueprintModifierValueKind.MULTIPLIER, linear(0.5, 1.5)));

    assertThat(health(recipe, 40.0)).isEqualTo(new TargetValue(QualityState.ADJUSTED, 40.0));
  }

  @Test
  void aChosenQuality_drivesItsPositionOnly() {
    QualityRecipe recipe =
        recipe(
            contribution(MANDATORY, BlueprintModifierValueKind.MULTIPLIER, linear(0.5, 1.5)),
            contribution(OPTION, BlueprintModifierValueKind.MULTIPLIER, linear(0.5, 1.5)));

    QualityEvaluation evaluation =
        QualityFormula.evaluate(recipe, List.of(new QualityEntry(OPTION, 1000)));

    assertThat(((QualityEvaluation.Evaluated) evaluation).valueOf(HEALTH, 40.0))
        .isEqualTo(new TargetValue(QualityState.ADJUSTED, 60.0));
  }

  @Test
  void aRecipeWithoutModifiers_leavesTheBaseValue() {
    assertThat(health(recipe(), 40.0)).isEqualTo(new TargetValue(QualityState.UNCHANGED, 40.0));
  }

  @Test
  void aValueNoModifierNames_keepsItsBase_besideAnAdjustedOne() {
    QualityEvaluation.Evaluated evaluation =
        (QualityEvaluation.Evaluated)
            QualityFormula.evaluate(
                recipe(contribution(MANDATORY, BlueprintModifierValueKind.MULTIPLIER, flat(2.0))),
                List.of());

    assertThat(evaluation.valueOf(DAMAGE, 13.0))
        .isEqualTo(new TargetValue(QualityState.UNCHANGED, 13.0));
    assertThat(evaluation.valueOf(HEALTH, 40.0))
        .isEqualTo(new TargetValue(QualityState.ADJUSTED, 80.0));
  }

  @ParameterizedTest
  @CsvSource({"1.5", "-1", "1001", "NaN"})
  void aQualityThatIsNoIntegerFrom0To1000_isInvalid(double quality) {
    assertThat(QualityFormula.evaluate(recipe(), List.of(new QualityEntry(MANDATORY, quality))))
        .isEqualTo(new QualityEvaluation.Rejected(QualityRejection.INVALID_QUALITY));
  }

  @Test
  void twoQualitiesForOnePosition_areADuplicate() {
    assertThat(
            QualityFormula.evaluate(
                recipe(),
                List.of(new QualityEntry(MANDATORY, 0), new QualityEntry(MANDATORY, 1000))))
        .isEqualTo(new QualityEvaluation.Rejected(QualityRejection.DUPLICATE_SLOT));
  }

  @Test
  void aQualityForAnInactivePosition_isUnknown() {
    BlueprintRecipePosition inactive =
        new BlueprintRecipePosition(0, BlueprintCostRoot.OPTIONAL, 4, List.of());

    assertThat(QualityFormula.evaluate(recipe(), List.of(new QualityEntry(inactive, 500))))
        .isEqualTo(new QualityEvaluation.Rejected(QualityRejection.UNKNOWN_SLOT));
  }

  @Test
  void anUnchosenBranch_requiresASelectionForTheValuesItCouldChange() {
    QualityRecipe recipe = new QualityRecipe(Set.of(MANDATORY), List.of(), Set.of(HEALTH));

    QualityEvaluation.Evaluated evaluation =
        (QualityEvaluation.Evaluated) QualityFormula.evaluate(recipe, List.of());

    assertThat(evaluation.valueOf(HEALTH, 40.0))
        .isEqualTo(new TargetValue(QualityState.SELECTION_REQUIRED, null));
    assertThat(evaluation.valueOf(DAMAGE, 13.0))
        .isEqualTo(new TargetValue(QualityState.UNCHANGED, 13.0));
  }

  @Test
  void factorsAndSummandsOnOneValue_overlap() {
    QualityRecipe recipe =
        recipe(
            contribution(MANDATORY, BlueprintModifierValueKind.MULTIPLIER, flat(1.0)),
            contribution(OPTIONAL, BlueprintModifierValueKind.ADDITIVE, flat(0.0)));

    assertThat(health(recipe, 40.0))
        .isEqualTo(new TargetValue(QualityState.UNSUPPORTED_OVERLAP, null));
  }

  @Test
  void anIncompleteRange_isUnsupported() {
    QualityCurve curve =
        new QualityCurve(false, List.of(CurveSegment.authored(0.0, 1000.0, 0.5, null)), null);

    assertThat(
            health(
                recipe(contribution(MANDATORY, BlueprintModifierValueKind.MULTIPLIER, curve)),
                40.0))
        .isEqualTo(new TargetValue(QualityState.UNSUPPORTED_RANGE, null));
  }

  @Test
  void anAuthoredFraction_isRecoveredAsSingle_andAnIntegerStaysExact() {
    assertThat(CurveSegment.authoredEndpoint(1.1)).isEqualTo((double) 1.1f);
    assertThat(CurveSegment.authoredEndpoint(16_777_217.0)).isEqualTo(16_777_217.0);
    assertThat(CurveSegment.authoredEndpoint(null)).isNull();
  }
}
