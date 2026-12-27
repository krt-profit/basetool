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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedItemValues;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedPartQualities;
import de.greluc.krt.profit.basetool.backend.blueprint.api.CraftedValue;
import de.greluc.krt.profit.basetool.backend.blueprint.api.QualityEffect;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityResponse;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Blueprint;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintCostRoot;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintModifierValueKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePosition;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRecipePositionDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementGroup;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintRequirementModifier;
import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ValueAssumption;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Checks what other modules learn about a crafted item's values (REQ-INV-074, REQ-LCALC-001). */
@ExtendWith(MockitoExtension.class)
class CraftedItemValueServiceTest {

  private static final UUID BLUEPRINT = UUID.fromString("0e000001-0000-4000-8000-000000000063");
  private static final double TOLERANCE = 1e-3;
  private static final String SHIELD_KEY = BlueprintStatProperty.SHIELD_MAX_HEALTH.getPropertyKey();

  @Mock private BlueprintRepository blueprints;
  @Mock private GameItemStatRepository stats;
  @Mock private GameItemWeaponModeRepository weaponModes;

  private CraftedItemValues values;

  @BeforeEach
  void setUp() {
    values = new CraftedItemValueService(blueprints, stats, weaponModes);
  }

  @Test
  void aShipWeaponAtItsQualities_answersFromTheStoredBaseValues_withTheEstimatesMarked() {
    storeShipWeapon();

    RecipeQualityResponse answer =
        values.atQualities(BLUEPRINT, request(position(0), 1000)).orElseThrow();

    assertThat(answer.rejection()).isNull();
    assertThat(stat(answer, "health_maxhealth").value()).isCloseTo(1200.0, within(TOLERANCE));
    assertThat(stat(answer, "health_maxhealth").assumptions()).isEmpty();
    assertThat(answer.weaponModes())
        .singleElement()
        .satisfies(mode -> {
          assertThat(mode.fireRate()).isCloseTo(660.0, within(TOLERANCE));
          assertThat(mode.nominalDps()).isCloseTo(110.0, within(TOLERANCE));
          assertThat(mode.fireRateAssumptions())
              .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
        });
  }

  @Test
  void aBlueprintThatIsGone_answersNothing() {
    when(blueprints.findById(BLUEPRINT)).thenReturn(Optional.empty());

    assertThat(values.atQualities(BLUEPRINT, new RecipeQualityRequest(List.of(), List.of())))
        .isEmpty();
  }

  @Test
  void aCraftedPart_changesOnlyWhatItsRecipeNames_atItsQualities() {
    GameItem shield = item();
    Blueprint recipe = recipe(shield, group(0, SHIELD_KEY));
    when(blueprints.findListedByOutputItemIdIn(Set.of(shield.getId()))).thenReturn(List.of(recipe));
    CraftedPartQualities part =
        new CraftedPartQualities(shield.getId(), null, Map.of(position(0), 1000));

    QualityEffect effect = values.effectsOf(List.of(part)).get(part);

    assertThat(effect.valueOf(BlueprintStatProperty.SHIELD_MAX_HEALTH, 100.0).value())
        .isCloseTo(120.0, within(TOLERANCE));
    assertThat(effect.valueOf(BlueprintStatProperty.QUANTUM_SPEED, 7.0))
        .isEqualTo(new CraftedValue(7.0, List.of()));
    assertThat(effect.valueOf(BlueprintStatProperty.SHIELD_MAX_HEALTH, null).value()).isNull();
  }

  @Test
  void aQualityOnAPositionTheRecipeLacks_doesNotCount() {
    GameItem shield = item();
    Blueprint recipe = recipe(shield, group(0, SHIELD_KEY));
    when(blueprints.findListedByOutputItemIdIn(Set.of(shield.getId()))).thenReturn(List.of(recipe));
    CraftedPartQualities part =
        new CraftedPartQualities(shield.getId(), null, Map.of(position(3), 1000));

    assertThat(
            values
                .effectsOf(List.of(part))
                .get(part)
                .valueOf(BlueprintStatProperty.SHIELD_MAX_HEALTH, 100.0)
                .value())
        .isCloseTo(110.0, within(TOLERANCE));
  }

  @Test
  void onlyTheNamedOneOfSeveralRecipes_counts() {
    GameItem shield = item();
    Blueprint plain = recipe(shield, group(0, "health_maxhealth"));
    Blueprint strong = recipe(shield, group(0, SHIELD_KEY));
    when(blueprints.findListedByOutputItemIdIn(Set.of(shield.getId())))
        .thenReturn(List.of(plain, strong));
    CraftedPartQualities named =
        new CraftedPartQualities(shield.getId(), strong.getP4kUuid(), Map.of(position(0), 0));
    CraftedPartQualities unnamed = new CraftedPartQualities(shield.getId(), null, Map.of());
    CraftedPartQualities gone =
        new CraftedPartQualities(shield.getId(), UUID.randomUUID(), Map.of());

    Map<CraftedPartQualities, QualityEffect> effects =
        values.effectsOf(List.of(named, unnamed, gone));

    assertThat(effects).containsOnlyKeys(named);
    assertThat(effects.get(named).valueOf(BlueprintStatProperty.SHIELD_MAX_HEALTH, 100.0).value())
        .isCloseTo(100.0, within(TOLERANCE));
  }

  @Test
  void aShipWeaponsChangedFireRate_isMarked_andItsDamageIsNot() {
    GameItem weapon = item();
    weapon.setKind(GameItemKind.VEHICLE_WEAPON);
    Blueprint recipe =
        recipe(
            weapon,
            group(0, BlueprintStatProperty.WEAPON_FIRE_RATE.getPropertyKey()),
            group(1, BlueprintStatProperty.WEAPON_DAMAGE.getPropertyKey()));
    when(blueprints.findListedByOutputItemIdIn(Set.of(weapon.getId()))).thenReturn(List.of(recipe));
    CraftedPartQualities part =
        new CraftedPartQualities(
            weapon.getId(), null, Map.of(position(0), 1000, position(1), 1000));

    QualityEffect effect = values.effectsOf(List.of(part)).get(part);

    assertThat(effect.valueOf(BlueprintStatProperty.WEAPON_FIRE_RATE, 600.0).assumptions())
        .containsExactly(ValueAssumption.SHIP_WEAPON_FIRE_RATE);
    assertThat(effect.valueOf(BlueprintStatProperty.WEAPON_DAMAGE, 10.0).assumptions()).isEmpty();
  }

  @Test
  void noPart_readsNothing() {
    assertThat(values.effectsOf(List.of())).isEmpty();
    verifyNoInteractions(blueprints);
  }

  private static @NotNull GameItem item() {
    GameItem item = new GameItem();
    item.setId(UUID.randomUUID());
    return item;
  }

  private static @NotNull Blueprint recipe(
      @NotNull GameItem output, BlueprintRequirementGroup... groups) {
    Blueprint recipe = new Blueprint();
    recipe.setP4kUuid(UUID.randomUUID());
    recipe.setOutputItem(output);
    for (BlueprintRequirementGroup group : groups) {
      recipe.addRequirementGroup(group);
    }
    return recipe;
  }

  /** A ship weapon whose first position raises its health, its second its fire rate. */
  private void storeShipWeapon() {
    GameItem weapon = new GameItem();
    weapon.setId(UUID.randomUUID());
    weapon.setKind(GameItemKind.VEHICLE_WEAPON);
    Blueprint recipe = new Blueprint();
    recipe.setOutputItem(weapon);
    recipe.addRequirementGroup(group(0, "health_maxhealth"));
    recipe.addRequirementGroup(group(1, RecipeQualities.WEAPON_FIRE_RATE_KEY));
    when(blueprints.findById(BLUEPRINT)).thenReturn(Optional.of(recipe));

    GameItemStat health = new GameItemStat();
    health.setProperty(BlueprintStatProperty.HEALTH_MAX_HEALTH);
    health.setBaseValue(1000.0);
    health.setSource(GameItemStatSource.P4K);
    when(stats.findByGameItemId(weapon.getId())).thenReturn(List.of(health));

    GameItemWeaponMode mode = new GameItemWeaponMode();
    mode.setModeKind(WeaponFireModeKind.RAPID);
    mode.setPellets(1);
    mode.setDamagePerPellet(10.0);
    mode.setFireRate(600.0);
    when(weaponModes.findByGameItemIdOrderByPosition(weapon.getId())).thenReturn(List.of(mode));
  }

  /** An option group whose one modifier runs from ×1.0 at Q0 to ×1.2 at Q1000. */
  private static BlueprintRequirementGroup group(int option, @NotNull String propertyKey) {
    BlueprintRequirementModifier modifier = new BlueprintRequirementModifier();
    modifier.setPropertyKey(propertyKey);
    modifier.setValueKind(BlueprintModifierValueKind.MULTIPLIER);
    modifier.setValueRangeType("linear");
    modifier.setQualityMin(0.0);
    modifier.setQualityMax(1000.0);
    modifier.setModifierAtMinQuality(1.0);
    modifier.setModifierAtMaxQuality(1.2);
    modifier.setRecipePosition(position(option));
    BlueprintRequirementGroup group = new BlueprintRequirementGroup();
    group.setRecipePosition(position(option));
    group.addModifier(modifier);
    return group;
  }

  private static BlueprintRecipePosition position(int option) {
    return new BlueprintRecipePosition(0, BlueprintCostRoot.MANDATORY, null, List.of(option));
  }

  private static RecipeQualityRequest request(
      @NotNull BlueprintRecipePosition position, double quality) {
    return new RecipeQualityRequest(
        List.of(),
        List.of(
            new RecipeQualityRequest.RecipeQualityEntry(
                BlueprintRecipePositionDto.of(position), quality)));
  }

  private static RecipeQualityResponse.RecipeQualityStat stat(
      @NotNull RecipeQualityResponse answer, @NotNull String key) {
    return answer.stats().stream()
        .filter(stat -> stat.propertyKey().equals(key))
        .findFirst()
        .orElseThrow();
  }
}
