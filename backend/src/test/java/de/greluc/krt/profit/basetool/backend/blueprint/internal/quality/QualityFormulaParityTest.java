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

import static de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.CombatQualityVectors.number;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityRejection;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityState;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MetricState;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;

/**
 * Every case of the vendored p4kx conformance vectors ({@code catalog-combat-quality-v1.json},
 * formula version 1) yields the expected factory and crafted values of each part (REQ-INV-074).
 *
 * <p>The vectors' normalized inputs are mapped onto {@link QualityRecipe} and {@link
 * NominalProjectile} as the recipe view will map the stored catalogue. A beam, a charged mode and
 * ammunition without a unique selection are no nominal projectile actions: the fire-mode import
 * decides that (REQ-P4K-030), so for them the cases pin only that no formula applies. The {@code
 * ship} sums are those of a loadout, which the loadout module compares.
 */
class QualityFormulaParityTest {

  private static final String SELECTED = "selected";

  private static final String DAMAGE = "damagePerProjectile";

  private static final String RPM = "rpm";

  private static final String MAX_HEALTH = "maxHealth";

  private static final Set<String> REJECTIONS =
      Set.of("invalidQuality", "duplicateSlot", "unknownSlot");

  private static final CombatQualityVectors VECTORS =
      CombatQualityVectors.read("catalog-combat-quality-v1.json");

  private static final JsonNode DOCUMENT = VECTORS.document();

  @TestFactory
  Stream<DynamicTest> everyVector_yieldsItsExpectedPartValues() {
    assertThat(DOCUMENT.path("formulaVersion").intValue())
        .isEqualTo(QualityFormula.FORMULA_VERSION);
    assertThat(DOCUMENT.path("defaultQuality").intValue())
        .isEqualTo(QualityFormula.DEFAULT_QUALITY);
    List<DynamicTest> tests = new ArrayList<>();
    for (JsonNode testCase : DOCUMENT.path("cases")) {
      for (JsonNode part : testCase.path("parts")) {
        String id = part.path("id").stringValue();
        JsonNode expected = testCase.path("expected").path("parts").path(id);
        tests.add(
            DynamicTest.dynamicTest(
                testCase.path("id").stringValue() + " / " + id,
                () -> {
                  assertThat(expected.isMissingNode()).as("expected values of %s", id).isFalse();
                  checkPart(part, expected);
                }));
      }
    }
    assertThat(tests).hasSizeGreaterThanOrEqualTo(DOCUMENT.path("cases").size());
    return tests.stream();
  }

  /**
   * Checks one part's factory and crafted profile.
   *
   * @param part the part's inputs
   * @param expected the part's expected profiles
   */
  private static void checkPart(@NotNull JsonNode part, @NotNull JsonNode expected) {
    JsonNode input = part.path("input");
    String kind = input.path("kind").stringValue();
    switch (kind) {
      case "shieldGenerator" -> {
        checkShield(input, null, expected.path("factory"));
        checkCrafted(
            part,
            expected.path("crafted"),
            evaluation -> checkShield(input, evaluation, expected.path("crafted")));
      }
      case "simpleProjectile" -> {
        if (!SELECTED.equals(input.path("ammoStatus").stringValue())) {
          assertThat(expected.path("factory").path("state").stringValue())
              .isEqualTo("unresolvedAmmo");
          assertThat(expected.path("crafted").path("state").stringValue())
              .isEqualTo("unresolvedAmmo");
          return;
        }
        checkProjectile(input, null, expected.path("factory"));
        checkCrafted(
            part,
            expected.path("crafted"),
            evaluation -> checkProjectile(input, evaluation, expected.path("crafted")));
      }
      default -> {
        assertThat(expected.path("factory").path("state").stringValue())
            .isEqualTo("unsupportedAction");
        assertThat(expected.path("crafted").path("state").stringValue())
            .isEqualTo("unsupportedAction");
      }
    }
  }

  /** Checks a crafted profile against an evaluation. */
  private interface CraftedCheck {

    /**
     * Checks the profile.
     *
     * @param evaluation the evaluation of the part's recipe
     */
    void check(@NotNull QualityEvaluation.Evaluated evaluation);
  }

  /**
   * Evaluates a part's recipe and checks a rejection or the crafted profile.
   *
   * @param part the part
   * @param crafted the expected crafted profile
   * @param check the check of an evaluated profile
   */
  private static void checkCrafted(
      @NotNull JsonNode part, @NotNull JsonNode crafted, @NotNull CraftedCheck check) {
    QualityEvaluation evaluation =
        QualityFormula.evaluate(
            VECTORS.recipe(part), CombatQualityVectors.qualities(part, part.path("qualities")));
    String state = crafted.path("state").stringValue();
    if (REJECTIONS.contains(state)) {
      assertThat(evaluation).isEqualTo(new QualityEvaluation.Rejected(rejection(state)));
      return;
    }
    assertThat(evaluation).isInstanceOf(QualityEvaluation.Evaluated.class);
    check.check((QualityEvaluation.Evaluated) evaluation);
  }

  /**
   * Checks a shield profile.
   *
   * @param input the part's inputs
   * @param evaluation the crafted evaluation, or {@code null} for the factory profile
   * @param expected the expected profile
   */
  private static void checkShield(
      @NotNull JsonNode input,
      QualityEvaluation.@Nullable Evaluated evaluation,
      @NotNull JsonNode expected) {
    Double base = number(input.path(MAX_HEALTH));
    JsonNode shield = expected.path("shield");
    if (evaluation == null) {
      assertThat(shield.path("state").stringValue())
          .isEqualTo(base == null ? state(QualityState.MISSING_INPUT) : "factory");
      VECTORS.assertClose(shield.path("value"), base);
      assertThat(expected.path("state").stringValue()).isEqualTo(profileState(base != null));
      return;
    }
    TargetValue value = evaluation.valueOf(MAX_HEALTH, base);
    assertTarget(shield, value);
    assertThat(expected.path("state").stringValue()).isEqualTo(profileState(value.value() != null));
  }

  /**
   * Checks a projectile profile.
   *
   * @param input the part's inputs
   * @param evaluation the crafted evaluation, or {@code null} for the factory profile
   * @param expected the expected profile
   */
  private static void checkProjectile(
      @NotNull JsonNode input,
      QualityEvaluation.@Nullable Evaluated evaluation,
      @NotNull JsonNode expected) {
    JsonNode projectile = expected.path("projectile");
    Map<String, Double> damage = new LinkedHashMap<>();
    JsonNode damageExpected = projectile.path(DAMAGE);
    for (Map.Entry<String, JsonNode> channel : input.path(DAMAGE).properties()) {
      double base = channel.getValue().doubleValue();
      Double value = base;
      if (evaluation != null) {
        TargetValue target = evaluation.valueOf(DAMAGE, base);
        assertThat(state(target.state())).isEqualTo(damageExpected.path("state").stringValue());
        value = target.value();
      }
      damage.put(channel.getKey(), value);
    }
    VECTORS.assertChannels(damageExpected.path("value"), damage);
    double baseRpm = input.path(RPM).doubleValue();
    Double rpm = baseRpm;
    if (evaluation != null) {
      TargetValue target = evaluation.valueOf(RPM, baseRpm);
      assertTarget(projectile.path(RPM), target);
      rpm = target.value();
    }
    NominalProjectile.Values values =
        NominalProjectile.of(
            damage,
            input.path("pelletCount").intValue(),
            number(input.path("launcherDamageMultiplier")),
            rpm,
            number(input.path("speedMetresPerSecond")),
            number(input.path("lifetimeSeconds")));
    assertChannelMetric(projectile.path("alpha"), values.alpha());
    assertChannelMetric(projectile.path("nominalDps"), values.nominalDps());
    JsonNode distance = projectile.path("travelDistanceMetres");
    assertThat(state(values.flightDistance().state()))
        .isEqualTo(distance.path("state").stringValue());
    VECTORS.assertClose(distance.path("value"), values.flightDistance().value());
    boolean complete =
        values.alpha().state() == MetricState.COMPLETE
            && values.nominalDps().state() == MetricState.COMPLETE
            && values.flightDistance().state() == MetricState.COMPLETE;
    assertThat(expected.path("state").stringValue()).isEqualTo(profileState(complete));
  }

  private static void assertTarget(@NotNull JsonNode expected, @NotNull TargetValue actual) {
    assertThat(state(actual.state())).isEqualTo(expected.path("state").stringValue());
    VECTORS.assertClose(expected.path("value"), actual.value());
  }

  private static void assertChannelMetric(
      @NotNull JsonNode expected,
      @NotNull NominalProjectile.Metric<NominalProjectile.Channels> actual) {
    assertThat(state(actual.state())).isEqualTo(expected.path("state").stringValue());
    NominalProjectile.Channels channels = actual.value();
    if (channels == null) {
      assertThat(expected.path("value").isNull()).isTrue();
      return;
    }
    VECTORS.assertChannels(expected.path("value").path("channels"), channels.channels());
    VECTORS.assertClose(expected.path("value").path("total"), channels.total());
  }

  @NotNull
  private static String profileState(boolean complete) {
    return complete ? "complete" : "partial";
  }

  /**
   * Spells a state as the vectors do: lower camel case.
   *
   * @param state the state
   * @return its vector name
   */
  @NotNull
  private static String state(@NotNull Enum<?> state) {
    String[] words = state.name().toLowerCase(Locale.ROOT).split("_", -1);
    StringBuilder out = new StringBuilder(words[0]);
    for (int i = 1; i < words.length; i++) {
      out.append(Character.toUpperCase(words[i].charAt(0))).append(words[i].substring(1));
    }
    return out.toString();
  }

  @NotNull
  private static QualityRejection rejection(@NotNull String state) {
    for (QualityRejection rejection : QualityRejection.values()) {
      if (state(rejection).equals(state)) {
        return rejection;
      }
    }
    throw new AssertionError("unknown rejection " + state);
  }
}
