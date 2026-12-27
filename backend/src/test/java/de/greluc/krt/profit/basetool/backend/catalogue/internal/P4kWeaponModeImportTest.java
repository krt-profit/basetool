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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.ENCRYPTED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponAmmunitionRole.PRIMARY;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind.BEAM;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind.CHARGED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind.GATHERING;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind.OTHER;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind.RAPID;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind.SALVAGE_REPAIR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.api.DamageByType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemWeaponModeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponBurst;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponCharge;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponDelayUnit;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponModeDetails;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequence;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceMode;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponSequenceStep;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.assertj.core.groups.Tuple;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY stores a weapon's base values per fire mode and ammunition, keeps them while the
 * catalogue leaves the weapon's ammunition unstated, and removes a list the weapon no longer
 * carries only from a complete catalogue; every entry takes the origin of the weapon's stats
 * (REQ-P4K-030, REQ-P4K-085, ADR-0449).
 */
@SpringBootTest
@Transactional
class P4kWeaponModeImportTest {

  /** The fixture's SMG: a rapid mode with one bullet and a charged burst of the same bullet. */
  private static final UUID SMG = UUID.fromString("00335844-8889-4c40-b4c5-e4d8496838cf");

  /** The damage of one bullet of the SMG's charged burst at full charge: 13 energy times 1.2. */
  private static final double SMG_FULL_CHARGE_DAMAGE = 13 * 1.2;

  /** The item type of a ship's gun. */
  private static final String GUN = "WeaponGun";

  /** The combat bases, keyed by owner GUID. */
  private static final String COMBAT_BASES = "projections.weaponCombatBases";

  /** The ammunition selections, keyed by owner GUID. */
  private static final String AMMO_SELECTIONS = "projections.weaponProjectileAmmoSelections";

  /** The key field of the weapon datasets. */
  private static final String OWNER = "ownerGuid";

  /** The marker p4kx sets on a cell read from an encrypted archive entry. */
  private static final String MARKER = "containsEncryptedSource";

  /** The action nodes of each weapon, keyed by owner GUID. */
  private static final String WEAPON_ACTIONS = "configurations.weaponActions";

  /** The field naming the action a combat base or an ammunition selection belongs to. */
  private static final String ACTION = "actionSourceValueOrdinal";

  /** The source ordinal of the SMG's rapid action, its first node and mode 0's action. */
  private static final String RAPID_ACTION = "3451";

  /** The damage per second of {@link #BEAM_KIND}: 1500 energy and 250 distortion. */
  private static final double BEAM_DAMAGE_PER_SECOND = 1750;

  /** The distance in metres up to which {@link #BEAM_KIND} deals its full damage. */
  private static final double BEAM_FULL_DAMAGE_RANGE = 60;

  /** The distance in metres from which {@link #BEAM_KIND} deals no damage. */
  private static final double BEAM_ZERO_DAMAGE_RANGE = 180;

  /**
   * A beam node's kind in the shape p4kx exports, with the damage types as channels and both damage
   * ranges.
   */
  private static final String BEAM_KIND =
      """
      {"type":"beam","value":{
        "hitType":{"state":"present","value":"ElectricArc","containsEncryptedSource":false},
        "damagePerSecond":{"state":"present","containsEncryptedSource":false,"value":{
          "sourceType":{"state":"present","value":"DamageInfo","containsEncryptedSource":false},
          "type":"channels","value":{
            "physical":{"state":"present","value":0,"containsEncryptedSource":false},
            "energy":{"state":"present","value":1500,"containsEncryptedSource":false},
            "distortion":{"state":"present","value":250,"containsEncryptedSource":false},
            "thermal":{"state":"present","value":0,"containsEncryptedSource":false},
            "biochemical":{"state":"present","value":0,"containsEncryptedSource":false},
            "stun":{"state":"present","value":0,"containsEncryptedSource":false}}}},
        "damagePerSecondUnit":"damagePointsPerSecond",
        "fullDamageRange":{"state":"present","value":{"type":"f32","finite":60.0},
          "containsEncryptedSource":false},
        "fullDamageRangeUnit":"metres",
        "zeroDamageRange":{"state":"present","value":{"type":"f32","finite":180.0},
          "containsEncryptedSource":false},
        "zeroDamageRangeUnit":"metres"}}
      """;

  /** The health repair rate of the salvage beam the tool test puts into the fixture. */
  private static final double REPAIR_HEALTH_RATE = 10;

  /** The damage-map repair rate of the salvage beam the tool test puts into the fixture. */
  private static final double REPAIR_DAMAGE_MAP_RATE = 12;

  /** The material efficiency of the salvage beam the tool test puts into the fixture. */
  private static final double REPAIR_MATERIAL_EFFICIENCY = 0.8;

  /** A salvage beam node's kind in the shape p4kx exports. */
  private static final String SALVAGE_REPAIR_KIND =
      """
      {"type":"salvageRepair","value":{
        "hitType":{"state":"present","value":"ElectricArc","containsEncryptedSource":false},
        "salvageRepairMode":{"state":"present","value":"Salvage","containsEncryptedSource":false},
        "maxHealthRepairRate":{"state":"present","value":{"type":"f32","finite":10.0},
          "containsEncryptedSource":false},
        "maxDamageMapRepairRate":{"state":"present","value":{"type":"f32","finite":12.0},
          "containsEncryptedSource":false},
        "materialEfficiency":{"state":"present","value":{"type":"f32","finite":0.8},
          "containsEncryptedSource":false}}}
      """;

  /**
   * A node that fires the SMG's bullet in a sequence of one step; the delay, the unit and the mode
   * are left to fill in.
   */
  private static final String SEQUENCE_NODE =
      """
      {"sourceValueOrdinal":{"state":"present","value":"7001","containsEncryptedSource":false},
        "kind":{"type":"sequence","value":{"mode":%s,"sequenceEntries":[{
          "weaponAction":{"state":"present","value":0,"containsEncryptedSource":false},
          "actionSourceValueOrdinal":
            {"state":"present","value":"3451","containsEncryptedSource":false},
          "delay":%s,"unit":%s,
          "repetitions":{"state":"present","value":1,"containsEncryptedSource":false}}]}}}
      """;

  /** Parses the replacement nodes the beam and tool tests put into the fixture. */
  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private GameItemWeaponModeRepository modeRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesEachModeInListOrder_aChargedModeAtFullChargeWithoutAFireRate() {
    GameItem smg = item();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(modes(smg))
        .extracting(
            GameItemWeaponMode::getPosition,
            GameItemWeaponMode::getModeIndex,
            GameItemWeaponMode::getModeKind,
            GameItemWeaponMode::getAmmunitionRole,
            GameItemWeaponMode::getPellets,
            GameItemWeaponMode::getDamagePerPellet,
            GameItemWeaponMode::getFireRate,
            GameItemWeaponMode::getP4kValueOrigin)
        .containsExactly(
            tuple(0, 0, RAPID, PRIMARY, 1, 13.0, 800.0, UNENCRYPTED),
            tuple(1, 1, CHARGED, PRIMARY, 1, SMG_FULL_CHARGE_DAMAGE, null, UNENCRYPTED));
  }

  @Test
  void anApply_storesTheDamagePerTypeTheBurstAndTheChargeOfAMode() {
    GameItem smg = item();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getDetails)
        .containsExactly(
            new WeaponModeDetails(
                new DamageByType(0.0, 13.0, 0.0, 0.0, 0.0, 0.0),
                null,
                null,
                null,
                null,
                null,
                null),
            new WeaponModeDetails(
                new DamageByType(0.0, SMG_FULL_CHARGE_DAMAGE, 0.0, 0.0, 0.0, 0.0),
                new WeaponBurst(3, 0.3),
                new WeaponCharge(3.0, 0.8, true, false, 1.2),
                null,
                null,
                null,
                null));
  }

  @Test
  void aBeamMode_storesTheDamagePerSecondAndRangesOfItsBeamNode_withoutProjectilesOrFireRate() {
    GameItem smg = item();
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode actions = P4kReducedRecords.row(root, WEAPON_ACTIONS, OWNER, SMG.toString());
    ((ObjectNode) actions.get("actionNodes").get(0)).set("kind", MAPPER.readTree(BEAM_KIND));
    ObjectNode base = P4kReducedRecords.row(root, COMBAT_BASES, OWNER, SMG.toString());
    ((ObjectNode) base.get("model")).set("value", MAPPER.readTree("{\"type\":\"beam\"}"));
    base.putNull("ammunitionRecordIndex");
    ArrayNode selections = P4kReducedRecords.rows(root, AMMO_SELECTIONS);
    for (int index = selections.size() - 1; index >= 0; index--) {
      if (RAPID_ACTION.equals(P4kReducedRecords.text(selections.get(index), ACTION))) {
        selections.remove(index);
      }
    }

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(modes(smg))
        .extracting(
            GameItemWeaponMode::getModeIndex,
            GameItemWeaponMode::getModeKind,
            GameItemWeaponMode::getAmmunitionRole,
            GameItemWeaponMode::getPellets,
            GameItemWeaponMode::getDamagePerPellet,
            GameItemWeaponMode::getFireRate,
            GameItemWeaponMode::getDamagePerSecond,
            GameItemWeaponMode::getFullDamageRange,
            GameItemWeaponMode::getZeroDamageRange)
        .containsExactly(
            tuple(
                0,
                BEAM,
                null,
                null,
                null,
                null,
                BEAM_DAMAGE_PER_SECOND,
                BEAM_FULL_DAMAGE_RANGE,
                BEAM_ZERO_DAMAGE_RANGE),
            tuple(1, CHARGED, PRIMARY, 1, SMG_FULL_CHARGE_DAMAGE, null, null, null, null));
  }

  @Test
  void aToolBeamMode_storesItsKindOfItsOwnAndItsToolValues() {
    GameItem smg = item();
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode actions = P4kReducedRecords.row(root, WEAPON_ACTIONS, OWNER, SMG.toString());
    ((ObjectNode) actions.get("actionNodes").get(0))
        .set("kind", MAPPER.readTree(SALVAGE_REPAIR_KIND));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(modes(smg))
        .extracting(
            GameItemWeaponMode::getModeIndex,
            GameItemWeaponMode::getModeKind,
            GameItemWeaponMode::getHealthRepairRate,
            GameItemWeaponMode::getDamageMapRepairRate,
            GameItemWeaponMode::getMaterialEfficiency,
            GameItemWeaponMode::getHealingDoseRate,
            GameItemWeaponMode::getCollectionRate)
        .containsExactly(
            tuple(
                0,
                SALVAGE_REPAIR,
                REPAIR_HEALTH_RATE,
                REPAIR_DAMAGE_MAP_RATE,
                REPAIR_MATERIAL_EFFICIENCY,
                null,
                null),
            tuple(1, CHARGED, null, null, null, null, null));
  }

  @Test
  void aToolWithToolValuesOnly_isNotCountedAsAWeaponWithFireModes() {
    long before = modeRepository.countWeapons();
    GameItemWeaponMode gathering = mode(other("Hofstede-S0"), GATHERING);
    gathering.setCollectionRate(4.0);
    GameItemWeaponMode beam = mode(other("Lancet MH1"), BEAM);
    beam.setDamagePerSecond(BEAM_DAMAGE_PER_SECOND);
    modeRepository.saveAll(List.of(gathering, beam));
    entityManager.flush();

    assertThat(modeRepository.countWeapons()).isEqualTo(before + 1);
  }

  @Test
  void onlyAWeaponOfTheTypeWithTwoFireModes_isCountedAsHavingSeveral() {
    GameItem twoModes = ofType(other("Two-mode gun"), GUN);
    GameItem twoAmmunitions = ofType(other("Two-ammunition gun"), GUN);
    GameItem miningLaser = ofType(other("Two-mode mining laser"), "WeaponMining");
    modeRepository.saveAll(
        List.of(
            modeAt(twoModes, 0, 0),
            modeAt(twoModes, 1, 1),
            modeAt(twoAmmunitions, 0, 0),
            modeAt(twoAmmunitions, 1, 0),
            modeAt(miningLaser, 0, 0),
            modeAt(miningLaser, 1, 1)));
    entityManager.flush();

    assertThat(modeRepository.countWeaponsWithSeveralFireModes(GUN)).isEqualTo(1);
  }

  private static @NotNull GameItem ofType(@NotNull GameItem item, @NotNull String type) {
    item.setP4kType(type);
    return item;
  }

  private static @NotNull GameItemWeaponMode modeAt(
      @NotNull GameItem weapon, int position, int modeIndex) {
    GameItemWeaponMode mode = mode(weapon, RAPID);
    mode.setPosition(position);
    mode.setModeIndex(modeIndex);
    return mode;
  }

  @Test
  void aCellP4kxMarksEncrypted_storesEveryModeOfTheWeaponAsEncrypted() {
    GameItem smg = item();
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode base = P4kReducedRecords.row(root, COMBAT_BASES, OWNER, SMG.toString());
    ((ObjectNode) base.get("model").get("value").get("values").get("fireRateRpm"))
        .put(MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(modes(smg)).hasSize(2).allMatch(mode -> mode.getP4kValueOrigin() == ENCRYPTED);
  }

  @Test
  void anUnchangedCatalogue_keepsTheSameRowsUntouched() {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<GameItemWeaponMode> first = modes(smg);

    runs.apply(nextBuild(P4kTestCatalogues.tree()), false);

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getId, GameItemWeaponMode::getVersion)
        .containsExactlyElementsOf(
            first.stream().map(mode -> tuple(mode.getId(), mode.getVersion())).toList());
  }

  @Test
  void anUnstatedAmmunition_keepsTheStoredModes() {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<GameItemWeaponMode> stored = modes(smg);
    ObjectNode unstated = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(unstated, AMMO_SELECTIONS, OWNER, SMG.toString());
    P4kReducedRecords.remove(unstated, COMBAT_BASES, OWNER, SMG.toString());

    runs.apply(nextBuild(unstated), false);

    assertThat(modes(smg))
        .usingRecursiveFieldByFieldElementComparatorIgnoringFields(
            "id", "gameItem", "p4kValueOrigin", "createdAt", "updatedAt", "version")
        .containsExactlyElementsOf(stored)
        .extracting(GameItemWeaponMode::getP4kValueOrigin)
        .containsOnlyNulls();
  }

  @Test
  void aChargeTimeTheCatalogueCannotRead_keepsTheStoredModes_andIsReported_inAPreviewToo() {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    List<WeaponModeDetails> stored = details(smg);
    ObjectNode root = P4kTestCatalogues.tree();
    chargeOf(root).set("chargeTime", P4kCells.withState("unreadable"));
    byte[] catalogue = nextBuild(root);

    assertModeReported(runs.preview(catalogue).items().unknownValues(), "chargeTime");
    UUID runId = runs.apply(catalogue, false).runId();

    assertThat(details(smg)).isEqualTo(stored);
    assertThat(reportedModeFields(runId)).containsExactly("chargeTime");
  }

  @Test
  void aHeatTheCatalogueCannotRead_keepsTheStoredModes_andIsReported() {
    GameItem smg = item();
    ObjectNode first = P4kTestCatalogues.tree();
    rapidAction(first).set("heatPerShot", MAPPER.readTree(P4kCells.number(12)));
    runs.apply(P4kTestCatalogues.bytes(first), false);
    List<WeaponModeDetails> stored = details(smg);
    assertThat(stored.getFirst().heat()).isNotNull();
    ObjectNode second = P4kTestCatalogues.tree();
    rapidAction(second).set("heatPerShot", P4kCells.withState("invalid"));

    UUID runId = runs.apply(nextBuild(second), false).runId();

    assertThat(details(smg)).isEqualTo(stored);
    assertThat(reportedModeFields(runId)).containsExactly("heatPerShot");
  }

  @Test
  void aSequence_storesTheDelayTheUnitAndTheRepetitionsOfItsStep() {
    GameItem smg = item();

    runs.apply(
        P4kTestCatalogues.bytes(
            withSequence(P4kCells.number(0.5), P4kCells.text("Seconds"), P4kCells.text("Looping"))),
        false);

    assertThat(details(smg).getFirst().sequence())
        .isEqualTo(
            new WeaponSequence(
                WeaponSequenceMode.LOOPING,
                1,
                List.of(new WeaponSequenceStep(0, 0.5, WeaponDelayUnit.SECONDS, 1, true))));
    assertThat(modes(smg).getFirst().getP4kValueOrigin()).isEqualTo(UNENCRYPTED);
  }

  @ParameterizedTest
  @ValueSource(strings = {"delay", "unit", "mode"})
  void aSequenceTheCatalogueCannotRead_keepsTheStoredModes_andIsReported_inAPreviewToo(
      @NotNull String field) {
    GameItem smg = item();
    String delay = P4kCells.number(0.5);
    String unit = P4kCells.text("Seconds");
    String mode = P4kCells.text("Looping");
    runs.apply(P4kTestCatalogues.bytes(withSequence(delay, unit, mode)), false);
    List<WeaponModeDetails> stored = details(smg);
    ObjectNode root =
        withSequence(
            "delay".equals(field) ? P4kCells.UNREADABLE : P4kCells.number(2),
            "unit".equals(field) ? P4kCells.text("Frames") : unit,
            "mode".equals(field) ? P4kCells.text("Shuffled") : mode);
    byte[] catalogue = nextBuild(root);

    assertModeReported(runs.preview(catalogue).items().unknownValues(), field);
    UUID runId = runs.apply(catalogue, false).runId();

    assertThat(details(smg)).isEqualTo(stored);
    assertThat(reportedModeFields(runId)).containsExactly(field);
  }

  @Test
  void aCorrectedDelay_isStored() {
    GameItem smg = item();
    byte[] catalogue =
        P4kTestCatalogues.bytes(
            withSequence(P4kCells.number(0.5), P4kCells.text("Seconds"), P4kCells.text("Looping")));
    runs.apply(catalogue, false);
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(
            P4kKind.ITEM,
            SMG,
            "stats.weapon.fireModes[0].details.sequence.steps[0].delay",
            null,
            "0.75"));

    runs.apply(catalogue, true);

    assertThat(details(smg).getFirst().sequence().steps())
        .extracting(WeaponSequenceStep::delay)
        .containsExactly(0.75);
  }

  /**
   * Returns the fixture with the SMG's first fire mode wrapped into a sequence of one step.
   *
   * @param delay the cell of the step's delay
   * @param unit the cell of its unit
   * @param mode the cell of the sequence's mode
   * @return the tree
   */
  @NotNull
  private static ObjectNode withSequence(
      @NotNull String delay, @NotNull String unit, @NotNull String mode) {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode row = P4kReducedRecords.row(root, WEAPON_ACTIONS, OWNER, SMG.toString());
    ArrayNode nodes = (ArrayNode) P4kReducedRecords.value(row.get("actionNodes"));
    nodes.add(MAPPER.readTree(SEQUENCE_NODE.formatted(mode, delay, unit)));
    ((ObjectNode) P4kReducedRecords.value(row.get("fireActions")).get(0))
        .put("value", nodes.size() - 1);
    return root;
  }

  /**
   * Checks that a preview counts one value it could not read more than the fixture has.
   *
   * @param unknown the unknown values of the preview's items
   * @param field the field that cannot be read, for the message
   */
  private void assertModeReported(int unknown, @NotNull String field) {
    assertThat(unknown)
        .as("the unknown values with an unreadable %s", field)
        .isEqualTo(runs.preview(P4kTestCatalogues.fixtureBytes()).items().unknownValues() + 1);
  }

  /**
   * Lists the fields of fire modes a run could not read.
   *
   * @param runId the run
   * @return the last segment of each reported path, in report order
   */
  @NotNull
  private List<String> reportedModeFields(@NotNull UUID runId) {
    return P4kImportRuns.report(changeRepository, runId).stream()
        .filter(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .filter(change -> SMG.equals(change.getGuid()))
        .filter(change -> change.getFieldName().startsWith("weapon"))
        .map(change -> change.getFieldName().substring(change.getFieldName().lastIndexOf('.') + 1))
        .toList();
  }

  @NotNull
  private List<WeaponModeDetails> details(@NotNull GameItem item) {
    return modes(item).stream().map(GameItemWeaponMode::getDetails).toList();
  }

  /**
   * Finds the values of the SMG's charge.
   *
   * @param root the catalogue tree
   * @return the mutable values
   */
  @NotNull
  private static ObjectNode chargeOf(@NotNull ObjectNode root) {
    for (JsonNode row : P4kReducedRecords.rows(root, COMBAT_BASES)) {
      JsonNode model = P4kReducedRecords.value(row.get("model"));
      if (SMG.toString().equals(P4kReducedRecords.text(row, OWNER))
          && "charge".equals(P4kReducedRecords.text(model, "type"))) {
        return (ObjectNode) P4kReducedRecords.value(model.get("values"));
      }
    }
    throw new IllegalStateException("The SMG has no charge");
  }

  /**
   * Finds the payload of the SMG's rapid action.
   *
   * @param root the catalogue tree
   * @return the mutable payload
   */
  @NotNull
  private static ObjectNode rapidAction(@NotNull ObjectNode root) {
    JsonNode nodes =
        P4kReducedRecords.value(
            P4kReducedRecords.row(root, WEAPON_ACTIONS, OWNER, SMG.toString()).get("actionNodes"));
    JsonNode kind = P4kReducedRecords.value(P4kReducedRecords.value(nodes.get(0)).get("kind"));
    return (ObjectNode) P4kReducedRecords.value(kind.get("value"));
  }

  @Test
  void modesTheWeaponNoLongerStates_areRemovedFromACompleteCatalogueOnly() {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode partial = P4kTestCatalogues.tree();
    P4kReducedRecords.remove(partial, COMBAT_BASES, OWNER, SMG.toString());
    P4kReducedRecords.partial(partial, P4kReducedRecords.ITEMS);

    runs.apply(nextBuild(partial), false);
    assertThat(modes(smg)).hasSize(2);

    ObjectNode complete = P4kTestCatalogues.tree();
    P4kReducedRecords.rows(complete, COMBAT_BASES)
        .forEach(row -> ((ObjectNode) row).put(OWNER, UUID.randomUUID().toString()));
    runs.apply(buildAfterNext(complete), false, true);
    assertThat(modes(smg)).isEmpty();
  }

  @Test
  void aRepeatedEntry_isStoredBesideItsTwin_andTheOneTheExportDrops_countsAsVanished() {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.bytes(withRapidRates(700, 600)), false);
    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getModeIndex, GameItemWeaponMode::getFireRate)
        .containsExactly(tuple(0, 800.0), tuple(0, 700.0), tuple(0, 600.0), tuple(1, null));

    UUID runId = runs.apply(nextBuild(withRapidRates(600)), false).runId();

    assertThat(heldModes(runId)).containsExactly("1");
    List<Tuple> held =
        List.of(
            tuple(0, 0, 800.0, UNENCRYPTED),
            tuple(1, 0, 600.0, UNENCRYPTED),
            tuple(2, 0, 700.0, null),
            tuple(3, 1, null, UNENCRYPTED));
    assertThat(modes(smg)).extracting(P4kWeaponModeImportTest::placed).isEqualTo(held);

    UUID again = runs.apply(nextBuild(withRapidRates(600)), false).runId();

    assertThat(heldModes(again)).containsExactly("1");
    assertThat(modes(smg)).extracting(P4kWeaponModeImportTest::placed).isEqualTo(held);

    runs.apply(nextBuild(withRapidRates(600)), false, true);

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getFireRate)
        .containsExactly(800.0, 600.0, null);
  }

  @Test
  void aCorrectionOfARepeatedEntry_isStoredInAReadList_andOpensACaseInOneThatStays() {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.bytes(withRapidRates(600)), false);
    P4kCorrection correction =
        correctionRepository.saveAndFlush(
            P4kTestCorrections.curators(
                P4kKind.ITEM, SMG, "stats.weapon.fireModes[1].fireRate", null, "650"));
    ObjectNode unread = withRapidRates(600);
    chargeOf(unread).set("chargeTime", P4kCells.withState("unreadable"));

    runs.apply(nextBuild(unread), false);

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getFireRate)
        .containsExactly(800.0, 600.0, null);
    assertThat(caseRepository.findByReasonIn(P4kReviewReason.CORRECTION_REASONS))
        .filteredOn(reviewCase -> correction.getId().equals(reviewCase.getCorrectionId()))
        .singleElement()
        .extracting(P4kReviewCase::getReason)
        .isEqualTo(P4kReviewReason.CORRECTION_TARGET_MISSING);

    runs.apply(nextBuild(withRapidRates(600)), false);

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getFireRate)
        .containsExactly(800.0, 650.0, null);
  }

  /**
   * Returns the fixture with further combat bases of the SMG's rapid mode for the same bullet, the
   * shape of a repeater whose mode states one bullet at several rates.
   *
   * @param rates the discharges per minute of each further row
   * @return the tree
   */
  @NotNull
  private static ObjectNode withRapidRates(int... rates) {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode rapid = P4kReducedRecords.row(root, COMBAT_BASES, OWNER, SMG.toString());
    for (int rate : rates) {
      ObjectNode further = rapid.deepCopy();
      JsonNode model = P4kReducedRecords.value(further.get("model"));
      ((ObjectNode) P4kReducedRecords.value(model.get("values")))
          .set("fireRateRpm", MAPPER.readTree(P4kCells.cell(String.valueOf(rate))));
      P4kReducedRecords.rows(root, COMBAT_BASES).add(further);
    }
    return root;
  }

  @NotNull
  private static Tuple placed(@NotNull GameItemWeaponMode mode) {
    return tuple(
        mode.getPosition(), mode.getModeIndex(), mode.getFireRate(), mode.getP4kValueOrigin());
  }

  /**
   * Lists how many fire modes a run held back at the mass guard.
   *
   * @param runId the run
   * @return the count of each report row
   */
  @NotNull
  private List<String> heldModes(@NotNull UUID runId) {
    return P4kImportRuns.report(changeRepository, runId).stream()
        .filter(change -> change.getChangeType() == P4kChangeType.SWEEP_SKIPPED)
        .filter(change -> "weaponModes".equals(change.getClassName()))
        .map(P4kImportChange::getNewValue)
        .toList();
  }

  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"type\":null}"})
  void aNodeWhoseKindNamesNoType_makesAModeOfNoKnownKind_withoutAReport(@NotNull String kind) {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    UUID runId = runs.apply(nextBuild(withFirstKind(kind)), false).runId();

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getModeKind)
        .containsExactly(OTHER, CHARGED);
    assertThat(unreadTypes(runId)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"type\":5}", "{\"type\":\"volley\"}"})
  void aNodeWhoseTypeCannotBeUsed_isReported_andKeepsTheModes(@NotNull String kind) {
    GameItem smg = item();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    UUID runId = runs.apply(nextBuild(withFirstKind(kind)), false).runId();

    assertThat(modes(smg))
        .extracting(GameItemWeaponMode::getModeKind)
        .containsExactly(RAPID, CHARGED);
    assertThat(unreadTypes(runId)).containsExactly("unreadable");
  }

  @Test
  void aPreview_writesNoMode() {
    GameItem smg = item();

    runs.preview(P4kTestCatalogues.fixtureBytes());

    assertThat(modes(smg)).isEmpty();
  }

  /** The fixture with another kind of the SMG's first action node, the action of its mode 0. */
  private static ObjectNode withFirstKind(@NotNull String kind) {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode actions = P4kReducedRecords.row(root, WEAPON_ACTIONS, OWNER, SMG.toString());
    ((ObjectNode) actions.get("actionNodes").get(0)).set("kind", MAPPER.readTree(kind));
    return root;
  }

  private List<String> unreadTypes(@NotNull UUID runId) {
    return P4kImportRuns.report(changeRepository, runId).stream()
        .filter(change -> "weaponActions.actionNodes.kind.type".equals(change.getFieldName()))
        .map(P4kImportChange::getNewValue)
        .toList();
  }

  private GameItem item() {
    GameItem item = new GameItem();
    item.setName("Karna SMG");
    item.setP4kUuid(SMG);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }

  private GameItem other(String name) {
    GameItem item = new GameItem();
    item.setName(name);
    item.setP4kUuid(UUID.randomUUID());
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }

  private static GameItemWeaponMode mode(GameItem item, WeaponFireModeKind kind) {
    GameItemWeaponMode mode = new GameItemWeaponMode();
    mode.setGameItem(item);
    mode.setPosition(0);
    mode.setModeIndex(0);
    mode.setModeKind(kind);
    mode.setP4kValueOrigin(UNENCRYPTED);
    return mode;
  }

  private List<GameItemWeaponMode> modes(GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return modeRepository.findByGameItemIdOrderByPosition(item.getId());
  }

  private static byte[] nextBuild(ObjectNode tree) {
    return laterBuild(tree, 1);
  }

  private static byte[] buildAfterNext(ObjectNode tree) {
    return laterBuild(tree, 2);
  }

  private static byte[] laterBuild(ObjectNode tree, long step) {
    P4kTestCatalogues.build(tree)
        .put(
            "changeNumber", String.valueOf(Long.parseLong(P4kTestCatalogues.CHANGE_NUMBER) + step));
    return P4kTestCatalogues.bytes(tree);
  }
}
