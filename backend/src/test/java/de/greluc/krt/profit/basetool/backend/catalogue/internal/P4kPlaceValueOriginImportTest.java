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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigins;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * An APPLY stores the origin of every starmap object and shop value it states, bound to the value;
 * a value the catalogue no longer states loses it, and a preview stores none (REQ-P4K-085).
 */
@SpringBootTest
@Transactional
class P4kPlaceValueOriginImportTest {

  /** The reduced fixture's only shop, at the rest stop. */
  private static final String RESUPPLY = "CryAstro_Resupply_All";

  /** The dataset of the storage registrations. */
  private static final String INVENTORIES = "placements.locationInventories";

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private StarmapObjectRepository objectRepository;
  @Autowired private ShopRepository shopRepository;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @Test
  void anApply_storesTheOriginOfEveryStarmapValueItStates() {
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), true);

    StarmapObject restStop = object(P4kStorageRows.REST_STOP);
    P4kValueOrigins origins = restStop.getP4kValueOrigins();
    assertThat(origins.originOf("class_name", restStop.getClassName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("record_path", restStop.getRecordPath())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("type", restStop.getType())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("hide_in_starmap", restStop.getHideInStarmap()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("parent_id", restStop.getParentId())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("star_system", restStop.getStarSystem())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("position_x", restStop.getPositionX())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("position_z", restStop.getPositionZ())).isEqualTo(UNENCRYPTED);
    assertThat(origins.columns()).doesNotContainKey("storage_slots");
  }

  @Test
  void aRegistration_isAttested_untilACatalogueNoLongerStatesItCompletely() {
    runs.apply(P4kTestCatalogues.bytes(registered()), true);

    StarmapObject restStop = object(P4kStorageRows.REST_STOP);
    StarmapObject star = object(P4kStorageRows.PYRO_STAR);
    assertThat(restStop.getP4kValueOrigins().originOf("storage_slots", 1)).isEqualTo(UNENCRYPTED);
    assertThat(restStop.getP4kValueOrigins().originOf("storage_lawful", true))
        .isEqualTo(UNENCRYPTED);
    assertThat(
            star.getP4kValueOrigins()
                .originOf("storage_inventory_id", star.getStorageInventoryId()))
        .isEqualTo(UNENCRYPTED);

    runs.apply(
        P4kTestCatalogues.bytes(
            P4kTestCatalogues.withSelection(registered(), INVENTORIES, "explicit")),
        true);

    StarmapObject kept = object(P4kStorageRows.REST_STOP);
    assertThat(kept.getStorageSlots()).isEqualTo(1);
    assertThat(kept.getP4kValueOrigins().columns())
        .doesNotContainKeys("storage_slots", "storage_lawful");
    assertThat(object(P4kStorageRows.PYRO_STAR).getP4kValueOrigins().columns())
        .doesNotContainKey("storage_inventory_id");
  }

  @Test
  void anApply_storesTheOriginOfEveryShopValueItStates() {
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), true);

    Shop shop = shop();
    P4kValueOrigins origins = shop.getP4kValueOrigins();
    assertThat(origins.originOf("shop_key", shop.getShopKey())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("entity_guid", shop.getEntityGuid())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("entity_name", shop.getEntityName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("registry_name", shop.getRegistryName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("star_system", shop.getStarSystem())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("location_name", shop.getLocationName())).isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("commodity_exchange", shop.isCommodityExchange()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.originOf("inventory", shop.getInventory())).isEqualTo(ENCRYPTED);
    assertThat(shop.getStarmapObjectId()).isEqualTo(object(P4kStorageRows.REST_STOP).getId());
    assertThat(origins.originOf("starmap_object_id", shop.getStarmapObjectId()))
        .isEqualTo(UNENCRYPTED);
    assertThat(origins.columns()).doesNotContainKeys("kind", "brand");
  }

  @Test
  void aPreview_storesNoOrigin() {
    runs.apply(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()), true);
    StarmapObject restStop = object(P4kStorageRows.REST_STOP);
    restStop.setP4kValueOrigins(P4kValueOrigins.NONE);
    objectRepository.saveAndFlush(restStop);
    Shop shop = shop();
    shop.setP4kValueOrigins(P4kValueOrigins.NONE);
    shopRepository.saveAndFlush(shop);

    runs.preview(P4kTestCatalogues.bytes(P4kTestCatalogues.reducedTree()));

    assertThat(object(P4kStorageRows.REST_STOP).getP4kValueOrigins())
        .isEqualTo(P4kValueOrigins.NONE);
    assertThat(shop().getP4kValueOrigins()).isEqualTo(P4kValueOrigins.NONE);
  }

  /**
   * Builds the reduced fixture with the rest stop registered by one slot and the star's storage
   * redirected to it, every cell unencrypted.
   *
   * @return the catalogue tree
   */
  @NotNull
  private static ObjectNode registered() {
    return P4kStorageRows.withInventories(
        P4kTestCatalogues.reducedTree(),
        P4kStorageRows.inventory(
            P4kStorageRows.slots(P4kStorageRows.slot(P4kStorageRows.REST_STOP, true, true, false)),
            P4kStorageRows.redirects(
                P4kStorageRows.redirect(P4kStorageRows.PYRO_STAR, P4kStorageRows.REST_STOP))));
  }

  @NotNull
  private StarmapObject object(@NotNull UUID guid) {
    return objectRepository.findByP4kUuid(guid).orElseThrow();
  }

  @NotNull
  private Shop shop() {
    UUID guid = P4kShopFixtures.guid(P4kTestCatalogues.reducedTree(), RESUPPLY);
    return shopRepository.findAll().stream()
        .filter(shop -> guid.equals(shop.getP4kUuid()))
        .findFirst()
        .orElseThrow();
  }
}
