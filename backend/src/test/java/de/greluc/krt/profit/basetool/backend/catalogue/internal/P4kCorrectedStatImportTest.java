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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A correction of a stat or a fire mode is stored although the catalogue cannot read the value or
 * another one of its source, and what no correction reaches stays as stored (REQ-P4K-092).
 */
@SpringBootTest
@Transactional
class P4kCorrectedStatImportTest {

  /** The fixture's light armour arms with clothing values. */
  private static final UUID LIGHT_ARMS = UUID.fromString("de20695c-eb2f-4b68-be6f-9806cbd205a7");

  /** The fixture's SMG: mode 0 fires rapidly at 800 rounds per minute, mode 1 is charged. */
  private static final UUID SMG = UUID.fromString("00335844-8889-4c40-b4c5-e4d8496838cf");

  /** The shield generators, keyed by owner GUID. */
  private static final String SHIELDS = "configurations.shieldGenerators";

  /** The clothing resistances, keyed by owner GUID. */
  private static final String CLOTHING = "configurations.clothing";

  /** The combat bases of weapons, keyed by owner GUID. */
  private static final String COMBAT_BASES = "projections.weaponCombatBases";

  /** The ammunition records. */
  private static final String AMMUNITION = "definitions.ammoDefinitions";

  /** The class name of the bullet the SMG fires. */
  private static final String SMG_BULLET = "ksar_smg_energy_01_ammo_laser";

  /** The key field of the stat datasets. */
  private static final String OWNER = "ownerGuid";

  /** The state of a cell p4kx cannot read. */
  private static final String UNREADABLE = "unreadable";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemStatRepository statRepository;
  @Autowired private GameItemWeaponModeRepository modeRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void aCorrectionOfAnUnreadableStat_isStored() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    correct(P4kTestCatalogues.SHIELD, "stats.shield.maxHealth", "4000");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableShield()), false);

    assertThat(stats(shield)).contains(entry(BlueprintStatProperty.SHIELD_MAX_HEALTH, 4000.0));
  }

  @Test
  void aCorrectionToNoValueOfAnUnreadableStat_removesTheStoredOne() {
    GameItem shield = item(P4kTestCatalogues.SHIELD, "AllStop");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(stats(shield)).containsKey(BlueprintStatProperty.SHIELD_MAX_HEALTH);
    correct(P4kTestCatalogues.SHIELD, "stats.shield.maxHealth", "null");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableShield()), false);

    assertThat(stats(shield))
        .doesNotContainKey(BlueprintStatProperty.SHIELD_MAX_HEALTH)
        .containsKey(BlueprintStatProperty.HEALTH_MAX_HEALTH);
  }

  @Test
  void aCorrectionBesideAnUnreadableValueOfTheSameSource_isStored_andTheOtherValuesStay() {
    GameItem arms = item(LIGHT_ARMS, "Light arms");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    correct(LIGHT_ARMS, "stats.clothing.temperatureResistanceMin", "-45");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableMaximumTemperature()), false);

    assertThat(stats(arms))
        .contains(
            entry(BlueprintStatProperty.ARMOR_TEMPERATURE_MIN, -45.0),
            entry(BlueprintStatProperty.ARMOR_TEMPERATURE_MAX, 68.0));
  }

  @Test
  void aCorrectionEqualToAValueTheRunKeepsAsStored_isAppliedAndNotCountedAsFixed() {
    GameItem arms = item(LIGHT_ARMS, "Light arms");
    P4kCorrection correction =
        correct(LIGHT_ARMS, "stats.clothing.temperatureResistanceMin", "-38.0");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableMaximumTemperature()), false);

    assertThat(stats(arms)).contains(entry(BlueprintStatProperty.ARMOR_TEMPERATURE_MIN, -38.0));
    assertThat(caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS))
        .noneMatch(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()));
  }

  @Test
  void aCorrectionOfOneInputOfADamage_whoseOtherInputCannotBeRead_storesNothing() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    final double before = stats(smg).get(BlueprintStatProperty.WEAPON_DAMAGE);
    P4kCorrection correction = correct(SMG, "stats.weapon.ammo.damage.energy", "20");

    runs.apply(P4kTestCatalogues.bytes(withUnreadablePhysicalDamage()), false);

    assertThat(stats(smg)).contains(entry(BlueprintStatProperty.WEAPON_DAMAGE, before));
    assertThat(caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS))
        .filteredOn(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .extracting(P4kReviewCase::getReason)
        .containsExactly(P4kReviewReason.CORRECTION_TARGET_MISSING);
  }

  @Test
  void aCorrectionOfAWholeDamage_isStored_whicheverInputCannotBeRead() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    correct(SMG, "stats.weapon.ammo.damage", "{\"physical\":2.0,\"energy\":20.0}");

    runs.apply(P4kTestCatalogues.bytes(withUnreadablePhysicalDamage()), false);

    assertThat(stats(smg)).contains(entry(BlueprintStatProperty.WEAPON_DAMAGE, 22.0));
  }

  @Test
  void aCorrectionOfAModeBesideAnUnreadableOne_isStored_andTheUnreadableModeStays() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<GameItemWeaponMode> before = modes(smg);
    correct(SMG, "stats.weapon.fireModes[0].fireRate", "750");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableChargeTime()), false);

    assertThat(modes(smg))
        .extracting(
            GameItemWeaponMode::getModeIndex,
            GameItemWeaponMode::getDamagePerPellet,
            GameItemWeaponMode::getFireRate,
            GameItemWeaponMode::getDetails)
        .containsExactly(
            tuple(0, before.get(0).getDamagePerPellet(), 750.0, before.get(0).getDetails()),
            tuple(1, before.get(1).getDamagePerPellet(), null, before.get(1).getDetails()));
  }

  @Test
  void aCorrectionInsideTheUnreadableMode_changesTheStoredModeOnlyThere() {
    GameItem smg = item(SMG, "Karna SMG");
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<GameItemWeaponMode> before = modes(smg);
    correct(SMG, "stats.weapon.fireModes[1].pellets", "2");

    runs.apply(P4kTestCatalogues.bytes(withUnreadableChargeTime()), false);

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getPellets, GameItemWeaponMode::getDetails)
        .containsExactly(
            tuple(before.get(0).getPellets(), before.get(0).getDetails()),
            tuple(2, before.get(1).getDetails()));
  }

  @NotNull
  private static ObjectNode withUnreadableShield() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.row(root, SHIELDS, OWNER, P4kTestCatalogues.SHIELD.toString())
        .set("maxHealth", P4kCells.withState(UNREADABLE));
    return root;
  }

  /**
   * Returns the fixture without a readable physical damage of the SMG's bullet.
   *
   * @return the tree
   */
  @NotNull
  private static ObjectNode withUnreadablePhysicalDamage() {
    ObjectNode root = P4kTestCatalogues.tree();
    JsonNode bullet = P4kReducedRecords.row(root, AMMUNITION, "className", SMG_BULLET);
    ((ObjectNode) bullet.at("/projectileParams/value/kind/value/damage/value/value"))
        .set("physical", P4kCells.withState(UNREADABLE));
    return root;
  }

  @NotNull
  private static ObjectNode withUnreadableMaximumTemperature() {
    ObjectNode root = P4kTestCatalogues.tree();
    JsonNode row = P4kReducedRecords.row(root, CLOTHING, OWNER, LIGHT_ARMS.toString());
    ((ObjectNode) P4kReducedRecords.value(row.get("temperatureResistance")))
        .set("maxResistance", P4kCells.withState(UNREADABLE));
    return root;
  }

  @NotNull
  private static ObjectNode withUnreadableChargeTime() {
    ObjectNode root = P4kTestCatalogues.tree();
    for (JsonNode row : P4kReducedRecords.rows(root, COMBAT_BASES)) {
      JsonNode model = P4kReducedRecords.value(row.get("model"));
      if (SMG.toString().equals(P4kReducedRecords.text(row, OWNER))
          && "charge".equals(P4kReducedRecords.text(model, "type"))) {
        ((ObjectNode) P4kReducedRecords.value(model.get("values")))
            .set("chargeTime", P4kCells.withState(UNREADABLE));
      }
    }
    return root;
  }

  @NotNull
  private P4kCorrection correct(@NotNull UUID item, @NotNull String path, @NotNull String value) {
    return correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.ITEM, item, path, null, value));
  }

  @NotNull
  private GameItem item(@NotNull UUID guid, @NotNull String name) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(guid);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }

  @NotNull
  private Map<BlueprintStatProperty, Double> stats(@NotNull GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return statRepository.findByGameItemId(item.getId()).stream()
        .collect(Collectors.toMap(GameItemStat::getProperty, GameItemStat::getBaseValue));
  }

  @NotNull
  private List<GameItemWeaponMode> modes(@NotNull GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return modeRepository.findByGameItemIdOrderByPosition(item.getId());
  }
}
