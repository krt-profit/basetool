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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import jakarta.persistence.EntityManager;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * The P4K import stores the tags a vehicle gives its own ports and those it requires of their items
 * (REQ-P4K-102).
 */
@SpringBootTest
@Transactional
class P4kVehicleTagImportTest {

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private ShipTypeRepository shipTypeRepository;
  @Autowired private EntityManager entityManager;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheVehiclesTagsWithoutRepeats_andAnOmittedListAsEmpty() {
    ShipType titan = titan();

    runs.apply(P4kTestCatalogues.bytes(tagged()), false);

    ShipType stored = reload(titan);
    assertThat(stored.getItemPortTags()).containsExactly("$KRT_Titan", "Krt_Hull");
    assertThat(stored.getRequiredItemTags()).isEmpty();
    assertThat(stored.getP4kValueOrigins().originOf("item_port_tags", stored.getItemPortTags()))
        .isEqualTo(UNENCRYPTED);
    assertThat(
            stored
                .getP4kValueOrigins()
                .originOf("required_item_tags", stored.getRequiredItemTags()))
        .isEqualTo(UNENCRYPTED);
  }

  @Test
  void aCatalogueWithoutTheTags_storesNone() {
    ShipType titan = titan();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);

    ShipType stored = reload(titan);
    assertThat(stored.getItemPortTags()).isNull();
    assertThat(stored.getRequiredItemTags()).isNull();
  }

  @Test
  void anUnreadableList_andALaterCatalogueWithoutTheTags_keepTheStoredTags() {
    ShipType titan = titan();
    runs.apply(P4kTestCatalogues.bytes(tagged()), false);
    ObjectNode unreadable = tagged();
    ObjectNode ship = P4kReducedRecords.ship(unreadable, P4kTestCatalogues.PLAYER_SHIP);
    ship.putObject("itemPortTags")
        .put("state", "unreadable")
        .putNull("value")
        .putNull("containsEncryptedSource");

    runs.apply(P4kTestCatalogues.bytes(unreadable), false);
    ShipType kept = reload(titan);
    assertThat(kept.getItemPortTags()).containsExactly("$KRT_Titan", "Krt_Hull");
    assertThat(kept.getP4kValueOrigins().originOf("item_port_tags", kept.getItemPortTags()))
        .isNull();

    runs.apply(P4kTestCatalogues.fixtureBytes(), false);
    assertThat(reload(titan).getRequiredItemTags()).isEmpty();
  }

  /**
   * Builds the fixture catalogue whose Titan gives its own ports two tags, one of them twice, and
   * leaves the required tags out.
   *
   * @return the catalogue
   */
  @NotNull
  private static ObjectNode tagged() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode ship = P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP);
    ObjectNode offered = ship.putObject("itemPortTags").put("state", "present");
    offered.putArray("value").add("$KRT_Titan").add("Krt_Hull").add("$KRT_Titan");
    offered.put("containsEncryptedSource", false);
    ship.putObject("requiredItemTags")
        .put("state", "absent")
        .putNull("value")
        .put("containsEncryptedSource", false);
    return root;
  }

  /**
   * Saves the ship type the fixture's Titan matches.
   *
   * @return the saved ship type
   */
  @NotNull
  private ShipType titan() {
    ShipType ship = new ShipType();
    ship.setName("Aegis Avenger Titan");
    ship.setP4kUuid(P4kTestCatalogues.PLAYER_SHIP);
    ship.setSourceSystems(GameItemSourceSystem.BOTH);
    return shipTypeRepository.saveAndFlush(ship);
  }

  /**
   * Reads a ship type back from the database.
   *
   * @param ship the ship type
   * @return the stored row
   */
  @NotNull
  private ShipType reload(@NotNull ShipType ship) {
    entityManager.flush();
    entityManager.clear();
    return shipTypeRepository.findById(ship.getId()).orElseThrow();
  }
}
