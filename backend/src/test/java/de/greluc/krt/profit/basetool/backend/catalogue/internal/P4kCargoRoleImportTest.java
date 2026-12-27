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

import de.greluc.krt.profit.basetool.backend.catalogue.api.CargoPurpose;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores a ship's cargo by purpose (REQ-P4K-031): the normal cargo is the complete
 * freight, the workbench and mining storage and the installed total stay beside it, and an
 * incomplete freight changes no confirmed value.
 */
@SpringBootTest
@Transactional
class P4kCargoRoleImportTest {

  /** The fixture's Titan. */
  private static final UUID SHIP = P4kTestCatalogues.PLAYER_SHIP;

  /** The place of the Titan's nose port in its loadout. */
  private static final int NOSE = 2;

  /** The name of the Titan's nose port. */
  private static final String NOSE_NAME = "hardpoint_weapon_class2_nose";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ShipTypeLoadoutPortRepository portRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;
  private UUID titan;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    ShipType ship = new ShipType();
    ship.setName("Aegis Avenger Titan");
    ship.setP4kUuid(SHIP);
    ship.setSourceSystems(GameItemSourceSystem.BOTH);
    titan = shipTypeRepository.saveAndFlush(ship).getId();
  }

  @Test
  void aShipWithAWorkbench_takesTheFreightAsItsCargo_andKeepsTheRestBesideIt() {
    ShipType ship = apply(cargo(12.0, 2.0, 0.0, 14.0));

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightComplete()).isTrue();
    assertThat(ship.getCraftingScu()).isEqualByComparingTo("2");
    assertThat(ship.getMiningScu()).isEqualByComparingTo("0");
    assertThat(ship.getInstalledScu()).isEqualByComparingTo("14");
    assertThat(ship.tradeCapacityScu()).isEqualByComparingTo("12");
  }

  @ParameterizedTest
  @CsvSource({
    "freight,true,scu;freight_scu;freight_complete",
    "freight,,scu;freight_scu;freight_complete",
    "crafting,true,crafting_scu",
    "crafting,,crafting_scu",
    "mining,true,mining_scu",
    "mining,,mining_scu"
  })
  void eachRole_marksItsOwnColumnsAlone_andStaysConfirmed(
      @NotNull String role, @Nullable Boolean marker, @NotNull String encryptedColumns) {
    ObjectNode root = cargo(12.0, 2.0, 0.0, 14.0);
    ((ObjectNode) P4kReducedRecords.cargo(root, SHIP).get(role))
        .put("containsEncryptedSource", marker);

    ShipType ship = apply(root);
    P4kValueOrigins origins = ship.getP4kValueOrigins();

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightComplete()).isTrue();
    assertThat(ship.getCraftingScu()).isEqualByComparingTo("2");
    assertThat(ship.getMiningScu()).isEqualByComparingTo("0");
    List<String> encrypted = List.of(encryptedColumns.split(";"));
    Map<String, Object> stored =
        Map.of(
            "scu", ship.getScu(),
            "freight_scu", ship.getFreightScu(),
            "freight_complete", ship.getFreightComplete(),
            "installed_scu", ship.getInstalledScu(),
            "crafting_scu", ship.getCraftingScu(),
            "mining_scu", ship.getMiningScu());
    assertThat(stored)
        .allSatisfy((column, value) ->
            assertThat(origins.originOf(column, value))
                .as(column)
                .isEqualTo(
                    encrypted.contains(column)
                        ? P4kValueOrigin.ENCRYPTED
                        : P4kValueOrigin.UNENCRYPTED));
  }

  @Test
  void aConfirmedFreightOfZero_isACargoOfZero_besideAMiningStorage() {
    ShipType ship = apply(cargo(0.0, 0.0, 32.0, 32.0));

    assertThat(ship.getScu()).isEqualByComparingTo("0");
    assertThat(ship.tradeCapacityScu()).isEqualByComparingTo("0");
    assertThat(ship.getMiningScu()).isEqualByComparingTo("32");
  }

  @Test
  void aStoredInstalledTotal_isReplacedByTheFreight_onTheNextImport() {
    stored("14");

    assertThat(apply(cargo(12.0, 2.0, 0.0, 14.0)).getScu()).isEqualByComparingTo("12");
  }

  @Test
  void anInstalledTotalStoredAsCargo_isNoCapacity_whileTheRolesAreIncomplete() {
    stored("14");

    ShipType ship = apply(cargo(null, null, null, 14.0));

    assertThat(ship.getInstalledScu()).isEqualByComparingTo("14");
    assertThat(ship.getFreightComplete()).isFalse();
    assertThat(ship.getFreightScu()).isNull();
    assertThat(ship.getCraftingScu()).isNull();
    assertThat(ship.getMiningScu()).isNull();
    assertThat(ship.cargoCapacityScu()).isNull();
    assertThat(ship.tradeCapacityScu()).isNull();
  }

  @Test
  void anotherSourcesCargo_staysTheCapacity_whileTheRolesAreIncomplete() {
    stored("12");

    ShipType ship = apply(cargo(null, null, null, 14.0));

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.tradeCapacityScu()).isEqualByComparingTo("12");
  }

  @Test
  void anInstalledTotalStoredAsCargo_goesWithTheTotalThatIdentifiesIt() {
    stored("14");
    apply(cargo(null, null, null, 14.0));

    ShipType ship = apply(cargo(null, null, null, 16.0));

    assertThat(ship.getInstalledScu()).isEqualByComparingTo("16");
    assertThat(ship.getScu()).isNull();
    assertThat(ship.tradeCapacityScu()).isNull();
  }

  @Test
  void anIncompleteFreight_leavesAConfirmedOne_withoutItsOrigin() {
    apply(cargo(12.0, 2.0, 0.0, 14.0));

    ShipType ship = apply(cargo(null, null, null, 14.0));

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightComplete()).isTrue();
    assertThat(ship.getCraftingScu()).isEqualByComparingTo("2");
    assertThat(ship.tradeCapacityScu()).isEqualByComparingTo("12");
    assertThat(ship.getP4kValueOrigins().originOf("freight_scu", ship.getFreightScu())).isNull();
    assertThat(ship.getP4kValueOrigins().originOf("scu", ship.getScu())).isNull();
  }

  @Test
  void incompleteRoles_thenCompleteOnes_leadFromUnknownToTheFreight() {
    stored("14");

    assertThat(apply(cargo(null, null, null, 14.0)).tradeCapacityScu()).isNull();
    ShipType ship = apply(cargo(12.0, 2.0, 0.0, 14.0));

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.tradeCapacityScu()).isEqualByComparingTo("12");
    assertThat(ship.getCraftingScu()).isEqualByComparingTo("2");
  }

  @Test
  void aCorrectedCargo_standsWhileTheRolesAreIncomplete_andOnceTheyAreComplete() {
    stored("14");
    correct("cargoScu", "10");

    assertThat(apply(cargo(null, null, null, 14.0)).tradeCapacityScu()).isEqualByComparingTo("10");
    assertThat(apply(cargo(12.0, 2.0, 0.0, 14.0)).tradeCapacityScu()).isEqualByComparingTo("10");
  }

  @Test
  void aWorkbenchMountWithoutAPlacement_leavesTheStatedRolesAsTheyAre() {
    ObjectNode root = cargo(12.0, 2.0, 0.0, 14.0);
    P4kReducedRecords.cargoMount(root, SHIP, "crafting", NOSE);

    ShipType ship = apply(root);

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.getCraftingScu()).isEqualByComparingTo("2");
    assertThat(port(NOSE_NAME).getCargoPurpose()).isEqualTo(CargoPurpose.CRAFTING);
  }

  @Test
  void anIncompleteInstalledTotal_isNotStored() {
    ObjectNode root = cargo(12.0, 2.0, 0.0, 14.0);
    P4kReducedRecords.cargo(root, SHIP).put("scuComplete", false);

    ShipType ship = apply(root);

    assertThat(ship.getInstalledScu()).isNull();
    assertThat(ship.getScu()).isEqualByComparingTo("12");
  }

  @Test
  void aCorrectedCargo_andWorkbenchStorage_replaceTheCatalogueValues() {
    correct("cargoScu", "10");
    correct("cargo.craftingScu", "4");

    ShipType ship = apply(cargo(12.0, 2.0, 0.0, 14.0));

    assertThat(ship.getScu()).isEqualByComparingTo("10");
    assertThat(ship.tradeCapacityScu()).isEqualByComparingTo("10");
    assertThat(ship.getCraftingScu()).isEqualByComparingTo("4");
  }

  @Test
  void aGridsPurpose_isStoredOnItsLoadoutPort_withItsOrigin() {
    ObjectNode root = cargo(null, null, null, 14.0);
    P4kReducedRecords.cargoMount(root, SHIP, "crafting", NOSE, 0);
    P4kReducedRecords.cargoMount(root, SHIP, "freight", NOSE);

    apply(root);

    assertThat(port(NOSE_NAME).getCargoPurpose()).isEqualTo(CargoPurpose.FREIGHT);
    assertThat(port(NOSE_NAME).getCargoPurposeValueOrigin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(port("hardpoint_class_2").getCargoPurpose()).isEqualTo(CargoPurpose.CRAFTING);
    assertThat(port("hardpoint_paint").getCargoPurpose()).isNull();
  }

  @Test
  void anUnreadablePurpose_keepsTheStoredOne_withoutItsOrigin_whileThePortHoldsTheSameItem() {
    ObjectNode known = cargo(null, null, null, 14.0);
    P4kReducedRecords.cargoMount(known, SHIP, "crafting", NOSE, 0);
    apply(known);
    ObjectNode unreadable = cargo(null, null, null, 14.0);
    P4kReducedRecords.cargoMount(unreadable, SHIP, null, NOSE, 0);
    P4kReducedRecords.cargoMount(unreadable, SHIP, "freight", NOSE);

    apply(unreadable);
    assertThat(port(NOSE_NAME).getCargoPurpose()).isEqualTo(CargoPurpose.FREIGHT);
    assertThat(unreadable()).contains("cargo.mounts");
    assertThat(port("hardpoint_class_2").getCargoPurpose()).isEqualTo(CargoPurpose.CRAFTING);
    assertThat(port("hardpoint_class_2").getCargoPurposeValueOrigin()).isNull();

    ObjectNode nose =
        P4kReducedRecords.port(P4kReducedRecords.loadout(unreadable, SHIP), NOSE_NAME);
    ((ObjectNode) P4kReducedRecords.port(nose, "hardpoint_class_2").get("itemGuid"))
        .put("value", P4kTestCatalogues.SHIELD.toString());
    apply(unreadable);
    assertThat(port("hardpoint_class_2").getCargoPurpose()).isNull();
  }

  @Test
  void anUnknownPurpose_isStoredAsNone_andReportedOncePerShip() {
    ObjectNode root = cargo(null, null, null, 14.0);
    P4kReducedRecords.cargoMount(root, SHIP, "ballroom", NOSE);
    P4kReducedRecords.cargoMount(root, SHIP, "ballroom", NOSE, 0);

    apply(root);

    assertThat(port(NOSE_NAME).getCargoPurpose()).isNull();
    assertThat(changeRepository.findAll())
        .filteredOn(change -> change.getChangeType() == P4kChangeType.UNKNOWN_VALUE)
        .filteredOn(change -> "cargo.mounts.purpose".equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> assertThat(change.getNewValue()).isEqualTo("ballroom"));
  }

  @ParameterizedTest
  @CsvSource({"complete,yes", "scu,much"})
  void aFreightThatCannotBeRead_keepsTheConfirmedOne_andIsReported(
      @NotNull String field, @NotNull String broken) {
    apply(cargo(12.0, 2.0, 0.0, 14.0));
    ObjectNode root = cargo(16.0, 2.0, 0.0, 18.0);
    ((ObjectNode) P4kReducedRecords.cargo(root, SHIP).get("freight")).put(field, broken);

    ShipType ship = apply(root);

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightComplete()).isTrue();
    assertThat(unreadable()).contains("scu", "freight_scu");
  }

  @Test
  void aNegativeTotal_keepsTheStoredOne_andIsReported() {
    apply(cargo(12.0, 2.0, 1.0, 15.0));

    ShipType ship = apply(cargo(-5.0, -2.0, -1.0, -8.0));

    assertThat(ship.getScu()).isEqualByComparingTo("12");
    assertThat(ship.getFreightScu()).isEqualByComparingTo("12");
    assertThat(ship.getCraftingScu()).isEqualByComparingTo("2");
    assertThat(ship.getMiningScu()).isEqualByComparingTo("1");
    assertThat(ship.getInstalledScu()).isEqualByComparingTo("15");
    assertThat(unreadable())
        .contains("scu", "freight_scu", "crafting_scu", "mining_scu", "installed_scu");
  }

  @Test
  void mountsThatCannotBeRead_keepTheStoredPurposes_andAreReported() {
    ObjectNode known = cargo(null, null, null, 14.0);
    P4kReducedRecords.cargoMount(known, SHIP, "crafting", NOSE, 0);
    apply(known);
    ObjectNode root = cargo(null, null, null, 14.0);
    P4kReducedRecords.cargo(root, SHIP).put("mounts", 5);

    apply(root);

    assertThat(port("hardpoint_class_2").getCargoPurpose()).isEqualTo(CargoPurpose.CRAFTING);
    assertThat(port("hardpoint_class_2").getCargoPurposeValueOrigin()).isNull();
    assertThat(unreadable()).contains("cargo.mounts");
  }

  @Test
  void aShipWhoseRecordNobodyCanName_keepsTheStoredPurposes() {
    ObjectNode known = cargo(null, null, null, 14.0);
    P4kReducedRecords.cargoMount(known, SHIP, "crafting", NOSE, 0);
    apply(known);
    P4kReducedRecords.row(known, P4kReducedRecords.SHIPS, "guid", SHIP.toString())
        .put("guid", "nobody");

    apply(known);

    assertThat(port("hardpoint_class_2").getCargoPurpose()).isEqualTo(CargoPurpose.CRAFTING);
    assertThat(port("hardpoint_class_2").getCargoPurposeValueOrigin()).isNull();
  }

  /** Lists the columns of the ship the reports call unreadable. */
  @NotNull
  private List<String> unreadable() {
    return changeRepository.findAll().stream()
        .filter(change -> change.getKind() == P4kKind.SHIP && SHIP.equals(change.getGuid()))
        .filter(change -> "unreadable".equals(change.getNewValue()))
        .map(P4kImportChange::getFieldName)
        .toList();
  }

  /**
   * Stores a cargo of another origin on the ship type.
   *
   * @param scu the cargo in SCU
   */
  private void stored(@NotNull String scu) {
    shipTypeRepository.findById(titan).orElseThrow().setScu(new BigDecimal(scu));
  }

  /**
   * Corrects a number of the ship's record.
   *
   * @param path the field path
   * @param value the corrected value as JSON
   */
  private void correct(@NotNull String path, @NotNull String value) {
    correctionRepository.saveAndFlush(
        P4kTestCorrections.curators(P4kKind.SHIP, SHIP, path, null, value));
  }

  /**
   * Builds the fixture catalogue whose Titan states its cargo by purpose.
   *
   * @param freight the freight, or {@code null} for an incomplete one
   * @param crafting the workbench storage, or {@code null} for an incomplete one
   * @param mining the mining storage, or {@code null} for an incomplete one
   * @param installed the installed total
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode cargo(
      @Nullable Double freight,
      @Nullable Double crafting,
      @Nullable Double mining,
      double installed) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.cargoByPurpose(root, SHIP, freight, crafting, mining, installed);
    return root;
  }

  /**
   * Applies a catalogue and reads the ship type back.
   *
   * @param root the catalogue
   * @return the stored ship type
   */
  @NotNull
  private ShipType apply(@NotNull ObjectNode root) {
    runs.apply(P4kTestCatalogues.bytes(root), false);
    entityManager.flush();
    entityManager.clear();
    return shipTypeRepository.findById(titan).orElseThrow();
  }

  /**
   * Reads a stored port of the ship type.
   *
   * @param name the port's name
   * @return the port
   */
  @NotNull
  private ShipTypeLoadoutPort port(@NotNull String name) {
    return portRepository.findAll().stream()
        .filter(port -> titan.equals(port.getShipTypeId()) && name.equals(port.getName()))
        .findFirst()
        .orElseThrow();
  }
}
