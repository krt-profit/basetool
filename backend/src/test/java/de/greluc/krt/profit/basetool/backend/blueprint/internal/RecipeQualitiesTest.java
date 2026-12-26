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

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityRejection;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityState;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityResponse;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintSlotStepDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintSlotStepType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatBaseDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceStep;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/** Checks the recipe view's values at chosen qualities against formula v1 (REQ-INV-074). */
class RecipeQualitiesTest {

  private static final String HEALTH = "health_maxhealth";
  private static final double TOLERANCE = 1e-4;

  @Test
  void twoPositionsOnOneStat_combineTheirChangesIntoOneValue() {
    Blueprint recipe = recipe(null, mandatory(0, HEALTH), mandatory(1, HEALTH));

    RecipeQualityResponse response =
        evaluate(recipe, List.of(), List.of(entry(position(0), 1000), entry(position(1), 500)));

    RecipeQualityResponse.RecipeQualityStat health = stat(response, HEALTH);
    assertThat(health.state()).isEqualTo(QualityState.ADJUSTED);
    assertThat(health.change()).isCloseTo(1.3, within(TOLERANCE));
    assertThat(health.value()).isCloseTo(1300.0, within(1e-3));
  }

  @Test
  void withoutQualities_everyPositionIsEvaluatedAtQ500_notLeftAtTheBaseValue() {
    Blueprint recipe = recipe(null, mandatory(0, HEALTH), mandatory(1, HEALTH));

    RecipeQualityResponse.RecipeQualityStat health =
        stat(evaluate(recipe, List.of(), List.of()), HEALTH);

    assertThat(health.value()).isCloseTo(1200.0, within(1e-3));
  }

  @Test
  void aFireMode_derivesAlphaAndDpsFromTheDamageAndFireRateAtTheQualities() {
    Blueprint recipe =
        recipe(
            null,
            mandatory(0, RecipeQualities.WEAPON_DAMAGE_KEY),
            mandatory(1, RecipeQualities.WEAPON_FIRE_RATE_KEY));

    RecipeQualityResponse response =
        evaluate(recipe, List.of(), List.of(entry(position(0), 1000), entry(position(1), 0)));

    RecipeQualityResponse.RecipeQualityWeaponMode mode = response.weaponModes().getFirst();
    assertThat(mode.damagePerPellet()).isCloseTo(12.0, within(TOLERANCE));
    assertThat(mode.fireRate()).isCloseTo(600.0, within(TOLERANCE));
    assertThat(mode.alpha()).isCloseTo(24.0, within(TOLERANCE));
    assertThat(mode.nominalDps()).isCloseTo(240.0, within(TOLERANCE));
  }

  @Test
  void aShipWeaponsChangedFireRate_isEstimated_andItsDamageAndAlphaStayEvidenced() {
    GameItem shipWeapon = new GameItem();
    shipWeapon.setKind(GameItemKind.VEHICLE_WEAPON);

    RecipeQualityResponse response = weaponAtFireRateQuality(shipWeapon, 1000);

    assertThat(stat(response, RecipeQualities.WEAPON_FIRE_RATE_KEY).assumptions())
        .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(stat(response, RecipeQualities.WEAPON_DAMAGE_KEY).assumptions()).isEmpty();
    RecipeQualityResponse.RecipeQualityWeaponMode mode = response.weaponModes().getFirst();
    assertThat(mode.fireRateAssumptions()).containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(mode.nominalDpsAssumptions()).containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(mode.alpha()).isCloseTo(24.0, within(TOLERANCE));
    assertThat(mode.nominalDps()).isCloseTo(288.0, within(TOLERANCE));
  }

  @Test
  void aSequencesDps_followsTheDamageQuality_butNotTheFireRateQuality() {
    GameItem shipWeapon = new GameItem();
    shipWeapon.setKind(GameItemKind.VEHICLE_WEAPON);
    Blueprint recipe =
        recipe(
            null,
            mandatory(0, RecipeQualities.WEAPON_DAMAGE_KEY),
            mandatory(1, RecipeQualities.WEAPON_FIRE_RATE_KEY));
    recipe.setOutputItem(shipWeapon);

    RecipeQualityResponse.RecipeQualityWeaponMode fasterOnly =
        sequenceAt(recipe, entry(position(0), 0), entry(position(1), 1000));
    RecipeQualityResponse.RecipeQualityWeaponMode stronger =
        sequenceAt(recipe, entry(position(0), 1000), entry(position(1), 1000));

    assertThat(fasterOnly.fireRate()).isCloseTo(720.0, within(TOLERANCE));
    assertThat(fasterOnly.fireRateAssumptions())
        .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(fasterOnly.nominalDps()).isCloseTo(40.0, within(TOLERANCE));
    assertThat(fasterOnly.nominalDpsAssumptions()).containsExactly(ValueAssumption.SEQUENCE_TIMING);
    assertThat(stronger.alpha()).isCloseTo(24.0, within(TOLERANCE));
    assertThat(stronger.nominalDps()).isCloseTo(48.0, within(TOLERANCE));
  }

  @Test
  void aSequence_hasNoDps_whileItsTimingIsNotStored_orItsDamageNeedsAChoice() {
    RecipeQualityResponse.RecipeQualityWeaponMode untimed =
        evaluate(
                recipe(null, mandatory(0, RecipeQualities.WEAPON_DAMAGE_KEY)),
                weaponMode(WeaponFireModeKind.SEQUENCE),
                List.of(),
                List.of())
            .weaponModes()
            .getFirst();
    RecipeQualityResponse.RecipeQualityWeaponMode undecided =
        sequenceAt(
            recipe(
                1,
                mandatory(0, RecipeQualities.WEAPON_DAMAGE_KEY),
                mandatory(1, RecipeQualities.WEAPON_DAMAGE_KEY)));

    assertThat(untimed.alpha()).isNotNull();
    assertThat(untimed.nominalDps()).isNull();
    assertThat(untimed.nominalDpsAssumptions()).isEmpty();
    assertThat(undecided.damageState()).isEqualTo(QualityState.SELECTION_REQUIRED);
    assertThat(undecided.nominalDps()).isNull();
    assertThat(undecided.nominalDpsAssumptions()).isEmpty();
  }

  private static RecipeQualityResponse.RecipeQualityWeaponMode sequenceAt(
      @NotNull Blueprint recipe, @NotNull RecipeQualityRequest.RecipeQualityEntry... qualities) {
    return evaluate(recipe, sequence(), List.of(), List.of(qualities)).weaponModes().getFirst();
  }

  @Test
  void aShipWeaponsFireRateThatAQualityLeavesAsItIs_isEvidenced() {
    GameItem shipWeapon = new GameItem();
    shipWeapon.setKind(GameItemKind.VEHICLE_WEAPON);

    RecipeQualityResponse response = weaponAtFireRateQuality(shipWeapon, 0);

    RecipeQualityResponse.RecipeQualityStat fireRate =
        stat(response, RecipeQualities.WEAPON_FIRE_RATE_KEY);
    assertThat(fireRate.state()).isEqualTo(QualityState.ADJUSTED);
    assertThat(fireRate.change()).isEqualTo(1.0);
    assertThat(fireRate.assumptions()).isEmpty();
    assertThat(response.weaponModes().getFirst().fireRateAssumptions()).isEmpty();
  }

  @Test
  void aShipGunTheP4kCreatedWithoutAKind_isRecognisedByItsType() {
    GameItem shipGun = new GameItem();
    shipGun.setWikiType("WeaponGun");

    assertThat(
            weaponAtFireRateQuality(shipGun, 1000).weaponModes().getFirst().fireRateAssumptions())
        .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
  }

  @Test
  void aPersonalWeaponsChangedFireRate_isEvidenced() {
    GameItem personalWeapon = new GameItem();
    personalWeapon.setKind(GameItemKind.WEAPON);
    personalWeapon.setWikiType("WeaponPersonal");

    RecipeQualityResponse response = weaponAtFireRateQuality(personalWeapon, 1000);

    assertThat(stat(response, RecipeQualities.WEAPON_FIRE_RATE_KEY).assumptions()).isEmpty();
    assertThat(response.weaponModes().getFirst().fireRateAssumptions()).isEmpty();
  }

  @Test
  void aShipWeaponsFireRateThatNoQualityChanges_isEvidenced() {
    Blueprint recipe = recipe(null, mandatory(0, RecipeQualities.WEAPON_DAMAGE_KEY));
    GameItem shipWeapon = new GameItem();
    shipWeapon.setKind(GameItemKind.VEHICLE_WEAPON);
    recipe.setOutputItem(shipWeapon);

    RecipeQualityResponse response = evaluate(recipe, List.of(), List.of());

    assertThat(response.weaponModes().getFirst().fireRateState()).isEqualTo(QualityState.UNCHANGED);
    assertThat(response.weaponModes().getFirst().fireRateAssumptions()).isEmpty();
  }

  @Test
  void aChooseOneRecipeWithoutAChoice_needsASelectionForTheOptionsStats() {
    Blueprint recipe = recipe(1, mandatory(0, HEALTH), mandatory(1, HEALTH));

    RecipeQualityResponse.RecipeQualityStat health =
        stat(evaluate(recipe, List.of(), List.of()), HEALTH);

    assertThat(health.state()).isEqualTo(QualityState.SELECTION_REQUIRED);
    assertThat(health.value()).isNull();
  }

  @Test
  void aChooseOneRecipeWithAChoice_countsOnlyTheChosenOption() {
    Blueprint recipe = recipe(1, mandatory(0, HEALTH), mandatory(1, HEALTH));

    RecipeQualityResponse response =
        evaluate(recipe, List.of(position(1)), List.of(entry(position(1), 1000)));

    assertThat(stat(response, HEALTH).value()).isCloseTo(1200.0, within(1e-3));
  }

  @Test
  void aQualityOfAnUnchosenOption_isRejectedAsAnUnknownSlot() {
    Blueprint recipe = recipe(1, mandatory(0, HEALTH), mandatory(1, HEALTH));

    RecipeQualityResponse response =
        evaluate(recipe, List.of(position(1)), List.of(entry(position(0), 1000)));

    assertThat(response.rejection()).isEqualTo(QualityRejection.UNKNOWN_SLOT);
    assertThat(response.stats()).isEmpty();
  }

  @Test
  void aMalformedSlotPath_isRejectedAsAnUnknownSlot() {
    Blueprint recipe = recipe(null, mandatory(0, HEALTH));
    BlueprintRecipePositionDto malformed =
        new BlueprintRecipePositionDto(
            0, List.of(new BlueprintSlotStepDto(BlueprintSlotStepType.OPTION, 0)));

    RecipeQualityResponse response =
        evaluate(
            recipe,
            List.of(),
            List.of(new RecipeQualityRequest.RecipeQualityEntry(malformed, 500)));

    assertThat(response.rejection()).isEqualTo(QualityRejection.UNKNOWN_SLOT);
  }

  @Test
  void aFractionalQuality_isRejectedAsInvalid() {
    Blueprint recipe = recipe(null, mandatory(0, HEALTH));

    RecipeQualityResponse response =
        evaluate(recipe, List.of(), List.of(entry(position(0), 500.5)));

    assertThat(response.rejection()).isEqualTo(QualityRejection.INVALID_QUALITY);
  }

  /** The weapon with ×1.2 damage at Q1000 and a fire rate from ×1.0 at Q0 to ×1.2 at Q1000. */
  private static RecipeQualityResponse weaponAtFireRateQuality(
      @NotNull GameItem weapon, int quality) {
    Blueprint recipe =
        recipe(
            null,
            mandatory(0, RecipeQualities.WEAPON_DAMAGE_KEY),
            mandatory(1, RecipeQualities.WEAPON_FIRE_RATE_KEY));
    recipe.setOutputItem(weapon);
    return evaluate(
        recipe, List.of(), List.of(entry(position(0), 1000), entry(position(1), quality)));
  }

  private static RecipeQualityResponse evaluate(
      @NotNull Blueprint recipe,
      @NotNull List<BlueprintRecipePositionDto> chosen,
      @NotNull List<RecipeQualityRequest.RecipeQualityEntry> qualities) {
    return evaluate(recipe, weaponMode(WeaponFireModeKind.RAPID), chosen, qualities);
  }

  /** A fire mode of two projectiles with 10 damage each at 600 discharges per minute. */
  private static GameItemWeaponMode weaponMode(@NotNull WeaponFireModeKind kind) {
    GameItemWeaponMode mode = new GameItemWeaponMode();
    mode.setModeKind(kind);
    mode.setPellets(2);
    mode.setDamagePerPellet(10.0);
    mode.setFireRate(600.0);
    return mode;
  }

  /** The {@link #weaponMode} as a sequence whose two steps wait a second in total. */
  private static GameItemWeaponMode sequence() {
    GameItemWeaponMode mode = weaponMode(WeaponFireModeKind.SEQUENCE);
    mode.setDetails(
        new WeaponModeDetails(
            new DamageByType(4.0, 6.0, 0.0, 0.0, 0.0, 0.0),
            null,
            null,
            null,
            null,
            null,
            new WeaponSequence(
                WeaponSequenceMode.LOOPING,
                2,
                List.of(
                    new WeaponSequenceStep(0, 0.75, WeaponDelayUnit.SECONDS, 1, true),
                    new WeaponSequenceStep(1, 240.0, WeaponDelayUnit.RPM, 1, true)))));
    return mode;
  }

  private static RecipeQualityResponse evaluate(
      @NotNull Blueprint recipe,
      @NotNull GameItemWeaponMode mode,
      @NotNull List<BlueprintRecipePositionDto> chosen,
      @NotNull List<RecipeQualityRequest.RecipeQualityEntry> qualities) {
    return RecipeQualities.of(
        recipe,
        List.of(
            new BlueprintStatBaseDto(
                HEALTH, 1000.0, BlueprintStatUnit.NONE, GameItemStatSource.SCWIKI)),
        List.of(mode),
        new RecipeQualityRequest(chosen, qualities));
  }

  private static RecipeQualityResponse.RecipeQualityStat stat(
      @NotNull RecipeQualityResponse response, @NotNull String key) {
    return response.stats().stream()
        .filter(stat -> stat.propertyKey().equals(key))
        .findFirst()
        .orElseThrow();
  }

  private static Blueprint recipe(
      @Nullable Integer requiredGroupCount, @NotNull BlueprintRequirementGroup... groups) {
    Blueprint recipe = new Blueprint();
    recipe.setRequiredGroupCount(requiredGroupCount);
    for (BlueprintRequirementGroup group : groups) {
      recipe.addRequirementGroup(group);
    }
    return recipe;
  }

  /**
   * A mandatory option group whose one modifier raises its stat from ×1.0 at Q0 to ×1.2 at Q1000.
   */
  private static BlueprintRequirementGroup mandatory(int option, @NotNull String propertyKey) {
    BlueprintRecipePosition position = stored(option);
    BlueprintRequirementModifier modifier = new BlueprintRequirementModifier();
    modifier.setPropertyKey(propertyKey);
    modifier.setValueKind(BlueprintModifierValueKind.MULTIPLIER);
    modifier.setValueRangeType("linear");
    modifier.setQualityMin(0.0);
    modifier.setQualityMax(1000.0);
    modifier.setModifierAtMinQuality(1.0);
    modifier.setModifierAtMaxQuality(1.2);
    modifier.setRecipePosition(position);
    BlueprintRequirementGroup group = new BlueprintRequirementGroup();
    group.setRecipePosition(position);
    group.addModifier(modifier);
    return group;
  }

  private static BlueprintRecipePosition stored(int option) {
    return new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(option));
  }

  private static BlueprintRecipePositionDto position(int option) {
    return BlueprintRecipePositionDto.of(stored(option));
  }

  private static RecipeQualityRequest.RecipeQualityEntry entry(
      @NotNull BlueprintRecipePositionDto position, double quality) {
    return new RecipeQualityRequest.RecipeQualityEntry(position, quality);
  }
}
