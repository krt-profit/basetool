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

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintStatProperty;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStat;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemStatRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY stores the origin of each item and manufacturer value it states, bound to the stored
 * value by a digest, and the origin of each blueprint stat base value; a value another writer
 * stores loses its origin (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kValueOriginImportTest {

  /** The fixture shield's manufacturer, GODI. */
  private static final UUID GODI = UUID.fromString("57bfcf3d-13f6-4c2c-b7c7-6bf8eacb8a24");

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private ManufacturerRepository manufacturerRepository;
  @Autowired private GameItemStatRepository statRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheOriginOfEveryItemAndManufacturerValueItStates() {
    Manufacturer godi = manufacturer();
    GameItem shield = shield();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    GameItem item = reload(shield);
    P4kValueOrigins origins = item.getP4kValueOrigins();
    assertThat(origins.originOf(P4kReportColumns.CLASS_NAME, item.getClassName()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("name", item.getName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf(P4kReportColumns.NAME_DE, item.getNameDe())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("manufacturer_id", item.getManufacturer())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("wiki_type", item.getWikiType())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("size_class", item.getSizeClass())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("grade", item.getGrade())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("item_class", item.getItemClass())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("mass", item.getMass())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("description_en", item.getDescriptionEn())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("name_key", item.getNameKey())).isEqualTo(UNENCRYPTED);
    assertThat(stats(item)).isNotEmpty().allMatch(stat -> stat.getP4kValueOrigin() == UNENCRYPTED);

    Manufacturer brand = manufacturerRepository.findById(godi.getId()).orElseThrow();
    P4kValueOrigins brandOrigins = brand.getP4kValueOrigins();
    assertThat(brandOrigins.originOf("abbreviation", brand.getAbbreviation()))
        .isEqualTo(UNENCRYPTED);
    assertThat(brandOrigins.originOf("name", brand.getName())).isEqualTo(UNENCRYPTED);
    assertThat(brandOrigins.originOf("description", brand.getDescription())).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aValueP4kxMarksEncrypted_isStoredWithThatOrigin() {
    GameItem shield = shield();
    ObjectNode root = P4kTestCatalogues.tree();
    ((ObjectNode) P4kReducedRecords.physics(root, P4kTestCatalogues.SHIELD).get("mass"))
        .put(MARKER, true);
    ((ObjectNode)
            P4kReducedRecords.row(
                    root,
                    "configurations.shieldGenerators",
                    "ownerGuid",
                    P4kTestCatalogues.SHIELD.toString())
                .get("maxHealth"))
        .putNull(MARKER);

    runs.apply(P4kTestCatalogues.bytes(root), false);

    GameItem item = reload(shield);
    assertThat(item.getP4kValueOrigins().originOf("mass", item.getMass())).isEqualTo(ENCRYPTED);
    assertThat(item.getP4kValueOrigins().originOf("name", item.getName())).isEqualTo(UNENCRYPTED);
    assertThat(statOrigins(item))
        .containsEntry(BlueprintStatProperty.SHIELD_MAX_HEALTH, ENCRYPTED)
        .containsEntry(BlueprintStatProperty.HEALTH_MAX_HEALTH, UNENCRYPTED);
  }

  @Test
  void anOriginOnlyChange_rewritesTheStatOriginOnTheNextApply() {
    GameItem shield = shield();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(statOrigins(reload(shield)))
        .containsEntry(BlueprintStatProperty.SHIELD_MAX_HEALTH, UNENCRYPTED);
    ObjectNode root = P4kTestCatalogues.tree();
    ((ObjectNode)
            P4kReducedRecords.row(
                    root,
                    "configurations.shieldGenerators",
                    "ownerGuid",
                    P4kTestCatalogues.SHIELD.toString())
                .get("maxHealth"))
        .put(MARKER, true);
    P4kTestCatalogues.build(root)
        .put("changeNumber", String.valueOf(Long.parseLong(P4kTestCatalogues.CHANGE_NUMBER) + 1));

    runs.apply(P4kTestCatalogues.bytes(root), false);

    assertThat(statOrigins(reload(shield)))
        .containsEntry(BlueprintStatProperty.SHIELD_MAX_HEALTH, ENCRYPTED)
        .containsEntry(BlueprintStatProperty.HEALTH_MAX_HEALTH, UNENCRYPTED);
  }

  @Test
  void aValueAnotherWriterStores_losesItsOrigin_untilAnApplyLeadsTheP4kValueBack() {
    GameItem shield = shield();
    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    GameItem item = reload(shield);
    String p4kName = item.getName();
    item.setName("AllStop (Wiki)");
    item.setMass(99.0);

    GameItem overwritten = reload(item);
    P4kValueOrigins origins = overwritten.getP4kValueOrigins();
    assertThat(origins.originOf("name", overwritten.getName())).isNull();
    assertThat(origins.originOf("mass", overwritten.getMass())).isNull();
    assertThat(origins.originOf("size_class", overwritten.getSizeClass())).isEqualTo(UNENCRYPTED);

    runs.apply(
        P4kTestCatalogues.withChangeNumber(
            String.valueOf(Long.parseLong(P4kTestCatalogues.CHANGE_NUMBER) + 1)),
        false);

    GameItem led = reload(overwritten);
    assertThat(led.getName()).isEqualTo(p4kName);
    assertThat(led.getP4kValueOrigins().originOf("name", led.getName())).isEqualTo(UNENCRYPTED);
    assertThat(led.getP4kValueOrigins().originOf("mass", led.getMass())).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aPreview_storesNoOrigin() {
    GameItem shield = shield();

    runs.preview(P4kTestCatalogues.fixtureBytes());

    assertThat(reload(shield).getP4kValueOrigins()).isEqualTo(P4kValueOrigins.NONE);
  }

  private GameItem shield() {
    GameItem item = new GameItem();
    item.setName("AllStop");
    item.setP4kUuid(P4kTestCatalogues.SHIELD);
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return gameItemRepository.save(item);
  }

  private Manufacturer manufacturer() {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setName("Gorgon");
    manufacturer.setAbbreviation("GOR");
    manufacturer.setP4kUuid(GODI);
    return manufacturerRepository.save(manufacturer);
  }

  private GameItem reload(GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return gameItemRepository.findById(item.getId()).orElseThrow();
  }

  private List<GameItemStat> stats(GameItem item) {
    entityManager.flush();
    entityManager.clear();
    return statRepository.findByGameItemId(item.getId());
  }

  private Map<BlueprintStatProperty, P4kValueOrigin> statOrigins(GameItem item) {
    return stats(item).stream()
        .collect(Collectors.toMap(GameItemStat::getProperty, GameItemStat::getP4kValueOrigin));
  }
}
