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

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedValue;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.CombatQualityVectors;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityEvaluation;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityFormula;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ResourceFlowUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceStep;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import tools.jackson.databind.JsonNode;

/**
 * The calculator's sums of a loadout match p4kx's conformance vectors: weapon groups and shields of
 * formula version 1, missiles, bursts, cargo and resource flows of version 2, fire sequences of
 * version 3 (REQ-LCALC-002).
 */
class LoadoutFormulaParityTest {

  private static final CombatQualityVectors FIRST =
      CombatQualityVectors.read("catalog-combat-quality-v1.json");
  private static final CombatQualityVectors SECOND =
      CombatQualityVectors.read("catalog-combat-quality-v2.json");
  private static final CombatQualityVectors THIRD =
      CombatQualityVectors.read("catalog-combat-quality-v3.json");

  /** The target of the vectors each property of a stored recipe stands for. */
  private static final Map<BlueprintStatProperty, String> TARGETS =
      Map.of(
          BlueprintStatProperty.WEAPON_DAMAGE, "damagePerProjectile",
          BlueprintStatProperty.WEAPON_FIRE_RATE, "rpm",
          BlueprintStatProperty.SHIELD_MAX_HEALTH, "maxHealth");

  @Test
  void theAnswer_namesTheVersionOfTheVectors() {
    assertThat(THIRD.document().path("formulaVersion").intValue())
        .isEqualTo(LoadoutCalculator.FORMULA_VERSION);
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
      List<CountedPart> parts = new ArrayList<>();
      for (JsonNode mount : vector.path("mounts")) {
        parts.add(
            CountedPartFixtures.missile(
                "pylon_" + parts.size(), mount.isNull() ? null : damage(mount, 1.0)));
      }
      checkChannels(vector.path("expected"), DamageValues.missiles(parts));
    }
  }

  @Test
  void aBurst_dealsItsAlphaPerShot() {
    for (JsonNode vector : SECOND.document().path("bursts")) {
      JsonNode shots = vector.path("shotCount");
      GameItemWeaponMode mode =
          PartValueFixtures.mode(
              0,
              0,
              WeaponFireModeKind.BURST,
              damage(vector.path("alpha"), 1.0),
              60.0,
              new WeaponBurst(shots.isNull() ? null : shots.intValue(), null));

      NominalProjectile.Channels burst =
          WeaponValues.of(
                  CountedPartFixtures.gun("nose", WeaponFireMode.of(mode), QualityEffect.NONE))
              .damagePerBurst();

      JsonNode expected = vector.path("expected");
      if (expected.isNull()) {
        assertThat(burst).isNull();
      } else {
        assertThat(burst).isNotNull();
        checkChannels(expected, burst);
      }
    }
  }

  @TestFactory
  List<DynamicTest> aSequence_dealsItsDamageOverItsDelays() {
    List<DynamicTest> tests = new ArrayList<>();
    for (JsonNode vector : THIRD.document().path("sequences")) {
      tests.add(
          DynamicTest.dynamicTest(vector.path("id").stringValue(), () -> checkSequence(vector)));
    }
    assertThat(tests).isNotEmpty();
    return tests;
  }

  private static void checkSequence(@NotNull JsonNode vector) {
    WeaponSequenceMode mode = WeaponSequenceMode.ofName(vector.path("mode").stringValue());
    JsonNode steps = vector.path("steps");
    List<WeaponFireMode> entries = new ArrayList<>();
    for (JsonNode step : steps) {
      int position = entries.size();
      Double alpha = number(step.path("alpha"));
      WeaponSequence sequence =
          new WeaponSequence(
              mode,
              steps.size(),
              List.of(
                  new WeaponSequenceStep(
                      position,
                      number(step.path("delay")),
                      WeaponDelayUnit.ofName(step.path("unit").stringValue()),
                      step.path("repetitions").intValue(),
                      true)));
      entries.add(
          WeaponFireMode.of(
              PartValueFixtures.sequence(
                  position,
                  alpha == null ? null : PartValueFixtures.damage(alpha, 0.0),
                  number(step.path("fireRate")),
                  sequence)));
    }

    LoadoutWeaponDto gun =
        WeaponValues.of(CountedPartFixtures.gun("nose", entries, QualityEffect.NONE));

    JsonNode expected = vector.path("expected");
    boolean estimated = "estimated".equals(expected.path("status").stringValue());
    THIRD.assertClose(
        expected.path("value"), gun.nominalDps() == null ? null : gun.nominalDps().total());
    assertThat(gun.nominalDpsAssumptions())
        .isEqualTo(estimated ? List.of(ValueAssumption.SEQUENCE_TIMING) : List.of());
  }

  @Test
  void cargo_addsUpTheGridsThatHoldAnything_andTheModuleMounted() {
    for (JsonNode vector : SECOND.document().path("cargo")) {
      for (JsonNode module : vector.path("modules")) {
        List<CountedPart> parts = new ArrayList<>();
        for (JsonNode grid : vector.path("grids")) {
          parts.add(
              CountedPartFixtures.grid(
                  "grid_" + parts.size(),
                  number(grid.path("scu")),
                  grid.path("miningOnly").booleanValue(),
                  grid.path("miningOnly").booleanValue()
                      ? CargoPurpose.MINING
                      : CargoPurpose.FREIGHT));
        }
        parts.add(
            CountedPartFixtures.grid(
                vector.path("slot").stringValue(),
                number(module.path("scu")),
                false,
                CargoPurpose.FREIGHT));
        checkNumber(module.path("expected"), CargoGrids.capacity(parts));
      }
    }
  }

  @Test
  void flows_addUpPerDirectionAndUnit() {
    for (JsonNode vector : SECOND.document().path("flows")) {
      boolean power = "power".equals(vector.path("resource").stringValue());
      boolean generated = "generated".equals(vector.path("direction").stringValue());
      ResourceFlowUnit unit = unit(vector.path("unit").stringValue());
      List<CountedPart> parts = new ArrayList<>();
      for (JsonNode input : vector.path("inputs")) {
        String slot = "component_" + parts.size();
        Double amount = number(input);
        parts.add(
            generated
                ? CountedPartFixtures.generator(slot, power, amount, unit)
                : CountedPartFixtures.consumer(slot, power, amount, unit));
      }

      LoadoutResourcesDto resources = ResourceValues.of(parts, null);

      LoadoutFlowsDto flows = power ? resources.power() : resources.cooling();
      LoadoutSumDto<Map<ResourceFlowUnit, Double>> sum =
          generated ? flows.generated() : flows.drawn();
      assertThat(sum).isNotNull();
      assertThat(sum.value()).containsOnlyKeys(unit);
      checkState(vector.path("expected"), sum);
      FIRST.assertClose(vector.path("expected").path("value"), sum.value().get(unit));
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
    Map<String, List<LoadoutWeaponDto>> groups = new HashMap<>();
    List<CountedPart> shields = new ArrayList<>();
    for (JsonNode mounted : testCase.path("loadouts").path(name)) {
      JsonNode part = parts.get(mounted.path("partId").stringValue());
      JsonNode input = part.path("input");
      QualityEffect quality =
          "factory".equals(name) ? QualityEffect.NONE : effect(evaluate(part, mounted));
      String slot =
          StreamSupport.stream(mounted.path("portPath").spliterator(), false)
              .map(JsonNode::stringValue)
              .collect(Collectors.joining("/"));
      if ("shieldGenerator".equals(input.path("kind").stringValue())) {
        shields.add(CountedPartFixtures.shield(slot, number(input.path("maxHealth")), quality));
      } else {
        groups
            .computeIfAbsent(group(mounted.path("group")), _ -> new ArrayList<>())
            .add(
                WeaponValues.of(
                    CountedPartFixtures.gun(slot, WeaponFireMode.of(mode(input)), quality)));
      }
    }
    JsonNode expected = testCase.path("expected").path("ship").path(name);
    assertThat(groups.keySet())
        .containsExactlyInAnyOrderElementsOf(expected.path("groups").propertyNames());
    groups.forEach((group, weapons) -> {
      JsonNode sums = expected.path("groups").path(group);
      checkChannels(sums.path("alpha"), DamageValues.alpha(weapons));
      checkChannels(sums.path("nominalDps"), DamageValues.nominalDps(weapons));
    });
    checkNumber(expected.path("maxHealth"), DefenceValues.of(shields, null).shieldCapacity());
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

  private static @NotNull QualityEffect effect(QualityEvaluation.@NotNull Evaluated quality) {
    return (property, base) ->
        new CraftedValue(quality.valueOf(TARGETS.get(property), base).value(), List.of());
  }

  /**
   * Builds the stored fire mode of a weapon of the vectors, whose damage carries the launcher's
   * multiplier.
   *
   * @param input the weapon's inputs
   * @return the mode, without a damage when the weapon has no ammunition selected
   */
  private static @NotNull GameItemWeaponMode mode(@NotNull JsonNode input) {
    boolean selected = "selected".equals(input.path("ammoStatus").stringValue());
    GameItemWeaponMode mode =
        PartValueFixtures.mode(
            0,
            0,
            WeaponFireModeKind.RAPID,
            selected
                ? damage(
                    input.path("damagePerProjectile"),
                    input.path("launcherDamageMultiplier").doubleValue())
                : null,
            number(input.path("rpm")),
            null);
    mode.setPellets(input.path("pelletCount").intValue());
    return mode;
  }

  /**
   * Builds a stored damage. A type the vector leaves out deals nothing.
   *
   * @param channels the damage by type
   * @param multiplier what each type is multiplied by
   * @return the damage
   */
  private static @NotNull DamageByType damage(@NotNull JsonNode channels, double multiplier) {
    assertThat(channels.propertyNames()).isSubsetOf("physical", "energy");
    return PartValueFixtures.damage(
        channels.path("physical").doubleValue(0.0) * multiplier,
        channels.path("energy").doubleValue(0.0) * multiplier);
  }

  private static @NotNull ResourceFlowUnit unit(@NotNull String unit) {
    return switch (unit) {
      case "powerSegmentResourceUnit" -> ResourceFlowUnit.POWER_SEGMENT;
      case "standardResourceUnit" -> ResourceFlowUnit.SRU_PER_SECOND;
      default -> throw new IllegalArgumentException(unit);
    };
  }

  private static @NotNull String group(@NotNull JsonNode group) {
    String type = group.path("type").stringValue();
    return group.has("id") ? type + ":" + group.path("id").stringValue() : type;
  }

  private static void checkChannels(
      @NotNull JsonNode expected, @Nullable LoadoutSumDto<NominalProjectile.Channels> actual) {
    assertThat(actual).isNotNull();
    checkState(expected, actual);
    checkChannels(expected.path("value"), actual.value());
  }

  /**
   * Compares damage; a type the vector leaves out has to deal nothing.
   *
   * @param expected the expected channels and total
   * @param actual the actual damage
   */
  private static void checkChannels(
      @NotNull JsonNode expected, NominalProjectile.@NotNull Channels actual) {
    Map<String, Double> stated = new HashMap<>(actual.channels());
    stated.keySet().retainAll(expected.path("channels").propertyNames());
    FIRST.assertChannels(expected.path("channels"), stated);
    FIRST.assertClose(expected.path("total"), actual.total());
  }

  private static void checkNumber(
      @NotNull JsonNode expected, @Nullable LoadoutSumDto<Double> actual) {
    assertThat(actual).isNotNull();
    checkState(expected, actual);
    FIRST.assertClose(expected.path("value"), actual.value());
  }

  private static void checkState(@NotNull JsonNode expected, @NotNull LoadoutSumDto<?> actual) {
    assertThat(actual.state().name().toLowerCase(Locale.ROOT))
        .isEqualTo(expected.path("state").stringValue());
  }
}
