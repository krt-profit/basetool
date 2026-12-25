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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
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
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The P4K import stores a ship's freight capacity with its completeness (REQ-P4K-031). */
@SpringBootTest
@Transactional
class P4kFreightImportTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String BASE_FACTS = "projections.shipBaseFacts";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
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
  void anApply_storesACompleteFreight_withItsOrigin() {
    runs.apply(P4kTestCatalogues.bytes(withFreight("46.5", true, "false")), false);

    ShipType stored = reload();
    assertThat(stored.getFreightScu()).isEqualByComparingTo("46.5");
    assertThat(stored.getFreightComplete()).isTrue();
    assertThat(stored.getP4kValueOrigins().originOf("freight_scu", stored.getFreightScu()))
        .isEqualTo(P4kValueOrigin.UNENCRYPTED);
  }

  @Test
  void aFreightThatTurnsIncomplete_isMarkedSo_andNoLongerCounts() {
    runs.apply(P4kTestCatalogues.bytes(withFreight("46.5", true, "null")), false);
    assertThat(reload().getP4kValueOrigins().originOf("freight_complete", true))
        .isEqualTo(P4kValueOrigin.ENCRYPTED);

    runs.apply(P4kTestCatalogues.bytes(withFreight("null", false, "null")), false);

    ShipType stored = reload();
    assertThat(stored.getFreightComplete()).isFalse();
    assertThat(stored.tradeCapacityScu()).isEqualTo(stored.getScu());
  }

  /**
   * Builds the fixture catalogue whose Titan states a freight capacity.
   *
   * @param scu the capacity as JSON
   * @param complete whether the total is complete
   * @param encrypted the marker as JSON
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode withFreight(
      @NotNull String scu, boolean complete, @NotNull String encrypted) {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode facts =
        P4kReducedRecords.row(
            root, BASE_FACTS, "shipGuid", P4kTestCatalogues.PLAYER_SHIP.toString());
    ((ObjectNode) facts.get("cargo"))
        .set(
            "freight",
            MAPPER.readTree(
                object(
                    "scu",
                    scu,
                    "complete",
                    String.valueOf(complete),
                    "containsEncryptedSource",
                    encrypted)));
    return root;
  }

  @NotNull
  private ShipType reload() {
    entityManager.flush();
    entityManager.clear();
    return shipTypeRepository.findById(titan).orElseThrow();
  }
}
