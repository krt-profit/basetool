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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStorageRegistration;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/**
 * The reduced reader carries p4kx's {@code containsEncryptedSource} marker of each starmap object
 * and shop value into the catalogue's origins, fail-closed (REQ-P4K-085).
 */
class P4kPlaceValueOriginReaderTest {

  /** The reduced fixture's only shop, at the rest stop. */
  private static final String RESUPPLY = "CryAstro_Resupply_All";

  /** The rest stop's type, {@code Manmade_VisibleOnInteraction}. */
  private static final String MANMADE = "4895b5bb-94ac-470a-bf6f-084a54a09be5";

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  private final P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();

  @Test
  void theFixtureRestStop_carriesTheOriginOfEachValue() {
    P4kStarmapObjectDto restStop =
        object(read(P4kTestCatalogues.reducedTree()), P4kStorageRows.REST_STOP);

    assertThat(restStop.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(restStop.type())
        .isEqualTo(new P4kSourced<>("Manmade_VisibleOnInteraction", UNENCRYPTED));
    assertThat(restStop.parentGuid())
        .isEqualTo(new P4kSourced<>(P4kStorageRows.PYRO_STAR.toString(), UNENCRYPTED));
    assertThat(restStop.hideInStarmap()).isEqualTo(new P4kSourced<>(false, UNENCRYPTED));
    assertThat(restStop.system()).isEqualTo(new P4kSourced<>("pyro", UNENCRYPTED));
    assertThat(restStop.position().origin()).isEqualTo(UNENCRYPTED);
    assertThat(restStop.coordinate(0)).isEqualTo(-4296207043.645);
    assertThat(restStop.storage()).isEqualTo(P4kSourced.absent());
  }

  @Test
  void aPlacementValueWithoutAMarker_isEncrypted() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode placement =
        P4kReducedRecords.row(
            root,
            "placements.starmapPlacements",
            "objectGuid",
            P4kStorageRows.REST_STOP.toString());
    ((ObjectNode) placement.get("system")).putNull(MARKER);
    ((ObjectNode) placement.get("position")).putNull(MARKER);

    P4kStarmapObjectDto restStop = object(read(root), P4kStorageRows.REST_STOP);

    assertThat(restStop.system()).isEqualTo(new P4kSourced<>("pyro", ENCRYPTED));
    assertThat(restStop.position().origin()).isEqualTo(ENCRYPTED);
  }

  @Test
  void anEncryptedTypeName_makesTheTypeEncrypted() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode type = P4kReducedRecords.row(root, "definitions.starmapTypes", "guid", MANMADE);
    ((ObjectNode) type.get("name")).put(MARKER, true);

    assertThat(object(read(root), P4kStorageRows.REST_STOP).type())
        .isEqualTo(new P4kSourced<>("Manmade_VisibleOnInteraction", ENCRYPTED));
  }

  @Test
  void aRegistration_takesTheStrictestOriginOfTheSlotsFoldedIntoIt() {
    ObjectNode encrypted = P4kStorageRows.slot(P4kStorageRows.REST_STOP, true, true, false);
    ((ObjectNode) encrypted.get("lawful")).put(MARKER, true);
    ObjectNode root =
        P4kStorageRows.withInventories(
            P4kTestCatalogues.reducedTree(),
            P4kStorageRows.inventory(
                P4kStorageRows.slots(
                    P4kStorageRows.slot(P4kStorageRows.REST_STOP, false, true, false)),
                P4kStorageRows.redirects(
                    P4kStorageRows.redirect(P4kStorageRows.PYRO_STAR, P4kStorageRows.REST_STOP))),
            P4kStorageRows.inventory(P4kStorageRows.slots(encrypted), P4kStorageRows.redirects()));

    P4kCatalogue catalogue = read(root);

    assertThat(object(catalogue, P4kStorageRows.REST_STOP).storage())
        .isEqualTo(new P4kSourced<>(new P4kStorageRegistration(2, true, true, false), ENCRYPTED));
    assertThat(object(catalogue, P4kStorageRows.PYRO_STAR).storageInventoryGuid())
        .isEqualTo(new P4kSourced<>(P4kStorageRows.REST_STOP.toString(), UNENCRYPTED));
  }

  @Test
  void theFixtureShop_carriesTheOriginOfEachValue() {
    P4kShopDto shop = shop(read(P4kTestCatalogues.reducedTree()));

    assertThat(shop.keyOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(shop.entityGuid())
        .isEqualTo(new P4kSourced<>("4ef6a804-2f3f-5f49-8ec4-4a8e4c8dad9c", UNENCRYPTED));
    assertThat(shop.system()).isEqualTo(new P4kSourced<>("pyro", UNENCRYPTED));
    assertThat(shop.registryName()).isEqualTo(new P4kSourced<>(RESUPPLY, UNENCRYPTED));
    assertThat(shop.location()).isEqualTo(new P4kSourced<>("rs_ext_pyro5_l2", UNENCRYPTED));
    assertThat(shop.commodityExchange()).isEqualTo(new P4kSourced<>(false, UNENCRYPTED));
    assertThat(shop.starmapObjectGuid())
        .isEqualTo(new P4kSourced<>(P4kStorageRows.REST_STOP.toString(), UNENCRYPTED));
    assertThat(shop.inventory())
        .isEqualTo(new P4kSourced<>("inv_landingservices_rs_full_0001", ENCRYPTED));
    assertThat(shop.kind()).isEqualTo(P4kSourced.absent());
  }

  @NotNull
  private P4kCatalogue read(@NotNull ObjectNode root) {
    return reader.read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  @NotNull
  private static P4kStarmapObjectDto object(@NotNull P4kCatalogue catalogue, @NotNull UUID guid) {
    return catalogue.starmapObjects().stream()
        .filter(object -> guid.toString().equals(object.guid()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static P4kShopDto shop(@NotNull P4kCatalogue catalogue) {
    return catalogue.shops().stream()
        .filter(shop -> RESUPPLY.equals(shop.registryName().value()))
        .findFirst()
        .orElseThrow();
  }
}
