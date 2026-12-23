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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import static de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.CombatQualityVectors.number;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.CombatQualityVectors;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityEvaluation;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityFormula;
import de.greluc.krt.profit.basetool.backend.catalogue.api.MetricState;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;

/**
 * The installed sums of a loadout match p4kx's conformance vectors: weapon groups and shields of
 * formula version 1, missiles, bursts, cargo and resource flows of version 2 (REQ-LCALC-002).
 */
class LoadoutFormulaParityTest {

  private static final CombatQualityVectors FIRST =
      CombatQualityVectors.read("catalog-combat-quality-v1.json");
  private static final CombatQualityVectors SECOND =
      CombatQualityVectors.read("catalog-combat-quality-v2.json");

  @Test
  void theAnswer_namesTheVersionOfTheVectors() {
    assertThat(SECOND.document().path("formulaVersion").intValue())
        .isEqualTo(LoadoutCalculationService.FORMULA_VERSION);
  }

  @TestFactory
  List<DynamicTest> everyLoadoutOfTheVectors_addsUpToItsGroupsAndShields() {
    List<DynamicTest> tests = new ArrayList<>();
    for (JsonNode testCase : FIRST.document().path("cases")) {
      for (String name : testCase.path("loadouts").propertyNames()) {
        tests.add(
            DynamicTest.dynamicTest(
                testCase.path("id").stringValue() + " / " + name,
                () -> checkLoadout(testCase, name)));
      }
    }
    assertThat(tests).isNotEmpty();
    return tests;
  }

  @Test
  void missiles_addUpOncePerMount() {
    for (JsonNode vector : SECOND.document().path("missiles")) {
      InstalledSum<NominalProjectile.Channels> sum = channelSum();
      for (JsonNode mount : vector.path("mounts")) {
        sum.add(part("mount"), mount.isNull() ? null : channels(mount), List.of());
      }
      checkChannels(vector.path("expected"), sum.total());
    }
  }

  @Test
  void aBurst_dealsItsAlphaPerShot() {
    for (JsonNode vector : SECOND.document().path("bursts")) {
      JsonNode shots = vector.path("shotCount");
      NominalProjectile.Metric<NominalProjectile.Channels> burst =
          NominalProjectile.perBurst(
              new NominalProjectile.Metric<>(MetricState.COMPLETE, channels(vector.path("alpha"))),
              shots.isNull() ? null : shots.intValue());
      JsonNode expected = vector.path("expected");
      if (expected.isNull()) {
        assertThat(burst.value()).isNull();
      } else {
        FIRST.assertChannels(expected.path("channels"), burst.value().channels());
        FIRST.assertClose(expected.path("total"), burst.value().total());
      }
    }
  }

  @Test
  void cargo_addsUpTheGridsThatHoldAnything_andTheModuleMounted() {
    for (JsonNode vector : SECOND.document().path("cargo")) {
      for (JsonNode module : vector.path("modules")) {
        InstalledSum<Double> sum = new InstalledSum<>(Double::sum);
        for (JsonNode grid : vector.path("grids")) {
          if (!grid.path("miningOnly").booleanValue()) {
            sum.add(part("grid"), number(grid.path("scu")), List.of());
          }
        }
        sum.add(part(vector.path("slot").stringValue()), number(module.path("scu")), List.of());
        checkNumber(module.path("expected"), sum.total());
      }
    }
  }

  @Test
  void flows_addUpPerDirectionAndUnit() {
    for (JsonNode vector : SECOND.document().path("flows")) {
      InstalledSum<Double> sum = new InstalledSum<>(Double::sum);
      for (JsonNode input : vector.path("inputs")) {
        sum.add(part("component"), number(input), List.of());
      }
      checkNumber(vector.path("expected"), sum.total());
    }
  }

  /**
   * Checks the weapon groups and the shields of one loadout.
   *
   * @param testCase the case
   * @param name the loadout's name
   */
  private static void checkLoadout(@NotNull JsonNode testCase, @NotNull String name) {
    Map<String, JsonNode> parts = new HashMap<>();
    testCase.path("parts").forEach(part -> parts.put(part.path("id").stringValue(), part));
    Map<String, InstalledSum<NominalProjectile.Channels>> alpha = new HashMap<>();
    Map<String, InstalledSum<NominalProjectile.Channels>> dps = new HashMap<>();
    InstalledSum<Double> shields = new InstalledSum<>(Double::sum);
    for (JsonNode mounted : testCase.path("loadouts").path(name)) {
      JsonNode part = parts.get(mounted.path("partId").stringValue());
      JsonNode input = part.path("input");
      QualityEvaluation.Evaluated quality = "factory".equals(name) ? null : evaluate(part, mounted);
      SlotPartDto slot =
          part(
              String.join(
                  "/",
                  StreamSupport.stream(mounted.path("portPath").spliterator(), false)
                      .map(JsonNode::stringValue)
                      .toList()));
      if ("shieldGenerator".equals(input.path("kind").stringValue())) {
        shields.add(slot, at(quality, "maxHealth", number(input.path("maxHealth"))), List.of());
        continue;
      }
      NominalProjectile.Values values = projectile(input, quality);
      String group = group(mounted.path("group"));
      alpha
          .computeIfAbsent(group, _ -> channelSum())
          .add(slot, values == null ? null : values.alpha().value(), List.of());
      dps.computeIfAbsent(group, _ -> channelSum())
          .add(slot, values == null ? null : values.nominalDps().value(), List.of());
    }
    JsonNode expected = testCase.path("expected").path("ship").path(name);
    assertThat(alpha.keySet())
        .containsExactlyInAnyOrderElementsOf(expected.path("groups").propertyNames());
    alpha.forEach((group, sum) ->
        checkChannels(expected.path("groups").path(group).path("alpha"), sum.total()));
    dps.forEach((group, sum) ->
        checkChannels(expected.path("groups").path(group).path("nominalDps"), sum.total()));
    checkNumber(expected.path("maxHealth"), shields.total());
  }

  /**
   * Evaluates a part's recipe at the qualities of its slot, which replace those of the part.
   *
   * @param part the part
   * @param mounted the slot
   * @return the evaluation
   */
  private static QualityEvaluation.@NotNull Evaluated evaluate(
      @NotNull JsonNode part, @NotNull JsonNode mounted) {
    JsonNode stated = mounted.has("qualities") ? mounted.path("qualities") : part.path("qualities");
    return (QualityEvaluation.Evaluated)
        QualityFormula.evaluate(FIRST.recipe(part), CombatQualityVectors.qualities(part, stated));
  }

  private static NominalProjectile.@Nullable Values projectile(
      @NotNull JsonNode input, QualityEvaluation.@Nullable Evaluated quality) {
    if (!"selected".equals(input.path("ammoStatus").stringValue())) {
      return null;
    }
    Map<String, Double> damage = new HashMap<>();
    for (Map.Entry<String, JsonNode> channel : input.path("damagePerProjectile").properties()) {
      damage.put(channel.getKey(), at(quality, "damagePerProjectile", number(channel.getValue())));
    }
    return NominalProjectile.of(
        damage,
        input.path("pelletCount").intValue(),
        number(input.path("launcherDamageMultiplier")),
        at(quality, "rpm", number(input.path("rpm"))),
        null,
        null);
  }

  private static @Nullable Double at(
      QualityEvaluation.@Nullable Evaluated quality,
      @NotNull String target,
      @Nullable Double base) {
    return quality == null ? base : quality.valueOf(target, base).value();
  }

  private static @NotNull String group(@NotNull JsonNode group) {
    String type = group.path("type").stringValue();
    return group.has("id") ? type + ":" + group.path("id").stringValue() : type;
  }

  private static @NotNull InstalledSum<NominalProjectile.Channels> channelSum() {
    return new InstalledSum<>(NominalProjectile.Channels::plus);
  }

  private static @NotNull SlotPartDto part(@NotNull String slot) {
    return new SlotPartDto(slot, null);
  }

  private static NominalProjectile.@NotNull Channels channels(@NotNull JsonNode damage) {
    Map<String, Double> channels = new HashMap<>();
    damage
        .properties()
        .forEach(channel -> channels.put(channel.getKey(), channel.getValue().doubleValue()));
    return NominalProjectile.Channels.of(channels);
  }

  private static void checkChannels(
      @NotNull JsonNode expected, @Nullable LoadoutSumDto<NominalProjectile.Channels> actual) {
    assertThat(actual).isNotNull();
    assertThat(actual.state().name().toLowerCase(Locale.ROOT))
        .isEqualTo(expected.path("state").stringValue());
    FIRST.assertChannels(expected.path("value").path("channels"), actual.value().channels());
    FIRST.assertClose(expected.path("value").path("total"), actual.value().total());
  }

  private static void checkNumber(
      @NotNull JsonNode expected, @Nullable LoadoutSumDto<Double> actual) {
    assertThat(actual).isNotNull();
    assertThat(actual.state().name().toLowerCase(Locale.ROOT))
        .isEqualTo(expected.path("state").stringValue());
    FIRST.assertClose(expected.path("value"), actual.value());
  }
}
