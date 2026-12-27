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
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY stores the origin of each ship type value it states, bound to the stored value by a
 * digest; a value the record no longer states loses its origin (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kShipValueOriginImportTest {

  /** The fixture Titan's manufacturer, AEGS. */
  private static final UUID AEGS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

  /** A manufacturer GUID that contradicts the Titan's name. */
  private static final UUID ANVL = UUID.fromString("b922abdb-0634-4358-9eee-60118f3cf3a7");

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;
  private Manufacturer aegis;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName("Aegis Dynamics");
    manufacturer.setAbbreviation("AEGS");
    manufacturer.setP4kUuid(AEGS);
    aegis = manufacturerRepository.saveAndFlush(manufacturer);
  }

  @Test
  void anApply_storesTheOriginOfEveryShipValueItStates() {
    ShipType titan = titan();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    ShipType ship = reload(titan);
    P4kValueOrigins origins = ship.getP4kValueOrigins();
    assertThat(origins.originOf(P4kReportColumns.CLASS_NAME, ship.getClassName()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("name", ship.getName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("manufacturer_id", ship.getManufacturer())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("crew_max", ship.getCrewMax())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("role", ship.getRole())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("career", ship.getCareer())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("size_class", ship.getSizeClass())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("description_en", ship.getDescriptionEn())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("name_key", ship.getNameKey())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("insurance_restore_on_claim", ship.getInsuranceRestoreOnClaim()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("insurance_ship_class_name", ship.getInsuranceShipClassName()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("insurance_claim_minutes", ship.getInsuranceClaimMinutes()))
        .isEqualTo(UNENCRYPTED);
    assertThat(
            origins.originOf(
                "insurance_mandatory_claim_minutes", ship.getInsuranceMandatoryClaimMinutes()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("insurance_expedite_fee", ship.getInsuranceExpediteFee()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("mass", ship.getMass())).isEqualTo(ENCRYPTED);
    assertThat(origins.originOf("health", ship.getHealth())).isEqualTo(ENCRYPTED);
    assertThat(origins.originOf("vehicle_kind", ship.getVehicleKind())).isEqualTo(ENCRYPTED);
    assertThat(origins.originOf("scu", ship.getScu())).isEqualTo(ENCRYPTED);
  }

  @Test
  void aShipTheRunCreates_isAttestedAsItIsStored() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);

    ShipType created =
        shipTypeRepository.findAll().stream()
            .filter(ship -> P4kTestCatalogues.PLAYER_SHIP.equals(ship.getP4kUuid()))
            .findFirst()
            .orElseThrow();
    P4kValueOrigins origins = created.getP4kValueOrigins();
    assertThat(origins.originOf("name", created.getName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("manufacturer_id", created.getManufacturer()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("crew_max", created.getCrewMax())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("mass", created.getMass())).isEqualTo(ENCRYPTED);
  }

  @Test
  void aCargoNoLongerStatedComplete_andAMissingInsurance_loseTheirOrigins() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.cargoByPurpose(root, P4kTestCatalogues.PLAYER_SHIP, null, null, null, 8.0);
    P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP).remove("insurance");

    runs.apply(P4kTestCatalogues.bytes(root), false);

    ShipType kept = reload(titan);
    P4kValueOrigins origins = kept.getP4kValueOrigins();
    assertThat(kept.getScu()).isNotNull();
    assertThat(origins.originOf("scu", kept.getScu())).isNull();
    assertThat(kept.getInsuranceExpediteFee()).isNotNull();
    assertThat(origins.originOf("insurance_expedite_fee", kept.getInsuranceExpediteFee())).isNull();
    assertThat(origins.originOf("name", kept.getName())).isEqualTo(UNENCRYPTED);
  }

  @Test
  void theManufacturerTakesTheOriginOfTheBrandInTheName_notOfTheGuidItBeats() {
    ShipType titan = titan();
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.shipManufacturer(root, P4kTestCatalogues.PLAYER_SHIP, ANVL);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    ShipType ship = reload(titan);
    assertThat(ship.getManufacturer().getId()).isEqualTo(aegis.getId());
    assertThat(ship.getP4kValueOrigins().originOf("manufacturer_id", ship.getManufacturer()))
        .isEqualTo(UNENCRYPTED);
  }

  @Test
  void anEncryptedManufacturerNameThatNamesTheBrand_makesTheManufacturerEncrypted() {
    ShipType titan = titan();
    ObjectNode root = P4kTestCatalogues.tree();
    ((ObjectNode) P4kReducedRecords.manufacturerLocalization(root, AEGS).get("name"))
        .put(MARKER, true);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    ShipType ship = reload(titan);
    assertThat(ship.getManufacturer().getId()).isEqualTo(aegis.getId());
    assertThat(ship.getP4kValueOrigins().originOf("manufacturer_id", ship.getManufacturer()))
        .isEqualTo(ENCRYPTED);
    assertThat(ship.getP4kValueOrigins().originOf("name", ship.getName())).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aPreview_storesNoOrigin() {
    ShipType titan = titan();

    runs.preview(P4kTestCatalogues.fixtureBytes());

    assertThat(reload(titan).getP4kValueOrigins()).isEqualTo(P4kValueOrigins.NONE);
  }

  @NotNull
  private ShipType titan() {
    ShipType ship = new ShipType();
    ship.setName("Aegis Avenger Titan");
    ship.setP4kUuid(P4kTestCatalogues.PLAYER_SHIP);
    ship.setSourceSystems(GameItemSourceSystem.BOTH);
    return shipTypeRepository.saveAndFlush(ship);
  }

  @NotNull
  private ShipType reload(@NotNull ShipType ship) {
    entityManager.flush();
    entityManager.clear();
    return shipTypeRepository.findById(ship.getId()).orElseThrow();
  }
}
