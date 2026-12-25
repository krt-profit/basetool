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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.ABSENT;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.component;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PowerPool;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PowerPoolKind;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipPowerPools;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** The P4K import stores a ship's power pools with their origin (REQ-P4K-119). */
@SpringBootTest
@Transactional
class P4kPowerPoolImportTest {

  /** The dataset of the resource networks. */
  private static final String NETWORKS = "declarations.resourceNetworkLinks";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;
  private UUID titan;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
    ShipType ship = new ShipType();
    ship.setName("Aegis Avenger Titan");
    ship.setP4kUuid(P4kTestCatalogues.PLAYER_SHIP);
    ship.setSourceSystems(GameItemSourceSystem.BOTH);
    titan = shipTypeRepository.saveAndFlush(ship).getId();
  }

  @Test
  void anApply_storesThePools_withTheirOrigin() {
    runs.apply(P4kTestCatalogues.bytes(withPool("FixedPowerPool")), false);

    ShipType stored = reload();
    assertThat(stored.getPowerPools())
        .isEqualTo(
            new ShipPowerPools(
                false, List.of(new PowerPool(0, PowerPoolKind.FIXED, "WeaponGun", 4, null))));
    assertThat(stored.getP4kValueOrigins().originOf("power_pools", stored.getPowerPools()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void anUnknownKindOfPool_isReported_andKeepsTheStoredPools() {
    runs.apply(P4kTestCatalogues.bytes(withPool("FixedPowerPool")), false);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(withPool("SharedPowerPool")), false).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change ->
            "powerPools.resourceNetworkPowerPools.itemPools.0.sourceType"
                .equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> {
          assertThat(change.getKind()).isEqualTo(P4kKind.SHIP);
          assertThat(change.getChangeType()).isEqualTo(P4kChangeType.UNKNOWN_VALUE);
          assertThat(change.getGuid()).isEqualTo(P4kTestCatalogues.PLAYER_SHIP);
        });
    assertThat(reload().getPowerPools().pools()).hasSize(1);
  }

  @Test
  void aChangedDistribution_readsDifferentlyInTheReport() {
    runs.apply(P4kTestCatalogues.bytes(withPool("FixedPowerPool")), false);
    ObjectNode root = withPool("FixedPowerPool");
    ObjectNode network =
        (ObjectNode)
            P4kReducedRecords.value(
                P4kReducedRecords.rows(root, NETWORKS).get(0).get("resourceNetworkPowerPools"));
    ((ObjectNode) network.get("maxDefaultDistribution")).put("value", true);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), false).runId();

    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> "power_pools".equals(change.getFieldName()))
        .singleElement()
        .satisfies(change -> assertThat(change.getNewValue()).isNotEqualTo(change.getOldValue()));
  }

  /**
   * Builds the fixture catalogue whose Titan has one power pool.
   *
   * @param kind the pool's source type
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode withPool(@NotNull String kind) {
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode rows = P4kReducedRecords.rows(root, NETWORKS);
    rows.removeAll();
    String pool =
        cell(
            object(
                "sourceType",
                text(kind),
                "itemType",
                text("WeaponGun"),
                "poolSize",
                cell("4"),
                "maxItemCount",
                ABSENT));
    rows.add(
        component(
            P4kTestCatalogues.PLAYER_SHIP.toString(),
            0,
            "resourceNetworkPowerPools",
            cell(
                object(
                    "maxDefaultDistribution",
                    cell("false"),
                    "itemPools",
                    cell("[" + pool + "]")))));
    return root;
  }

  @NotNull
  private ShipType reload() {
    entityManager.flush();
    entityManager.clear();
    return shipTypeRepository.findById(titan).orElseThrow();
  }
}
