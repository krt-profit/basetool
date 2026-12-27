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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kRecordCorrections;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kManufacturerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipInsurance;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStatSource;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The reduced reader carries p4kx's {@code containsEncryptedSource} marker of each item,
 * manufacturer and ship value into the catalogue's origins, fail-closed (REQ-P4K-085).
 */
class P4kValueOriginReaderTest {

  /** The fixture shield's manufacturer, GODI. */
  private static final UUID GODI = UUID.fromString("57bfcf3d-13f6-4c2c-b7c7-6bf8eacb8a24");

  /** The fixture Titan's manufacturer, AEGS. */
  private static final UUID AEGS = UUID.fromString("cf4a74bf-eb2c-462a-9b78-f7f2724c31d2");

  /** The text id of the fixture shield's name. */
  private static final String SHIELD_NAME_ID = "name:31:@item_NameSHLD_GODI_S01_AllStop";

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  /** The dataset the item health comes from. */
  private static final String DURABILITY = "configurations.durability";

  private final P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();

  @Test
  void theFixtureShield_andItsManufacturer_areUnencryptedThroughout() {
    P4kCatalogue catalogue = read(P4kTestCatalogues.tree());

    P4kItemDto shield = shield(catalogue);
    assertThat(shield.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(Objects.requireNonNull(shield.name()).origin()).isEqualTo(UNENCRYPTED);
    assertThat(Objects.requireNonNull(shield.description()).origin()).isEqualTo(UNENCRYPTED);
    assertThat(shield.type()).isEqualTo(new P4kSourced<>("Shield", UNENCRYPTED));
    assertThat(shield.size()).isEqualTo(new P4kSourced<>(1, UNENCRYPTED));
    assertThat(shield.grade()).isEqualTo(new P4kSourced<>(3, UNENCRYPTED));
    assertThat(shield.itemClass()).isEqualTo(new P4kSourced<>("Military", UNENCRYPTED));
    assertThat(shield.mass()).isEqualTo(new P4kSourced<>(120.0, UNENCRYPTED));
    assertThat(shield.manufacturerGuid()).isEqualTo(new P4kSourced<>(GODI.toString(), UNENCRYPTED));
    assertThat(Objects.requireNonNull(shield.stats()).origin()).isEqualTo(UNENCRYPTED);

    P4kManufacturerDto godi = godi(catalogue);
    assertThat(godi.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(godi.code()).isEqualTo(new P4kSourced<>("GODI", UNENCRYPTED));
    assertThat(Objects.requireNonNull(godi.name()).origin()).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aValueMarkedEncrypted_isReadEncrypted_andTheOthersStayUnencrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    cell(P4kReducedRecords.physics(root, P4kTestCatalogues.SHIELD), "mass").put(MARKER, true);

    P4kItemDto shield = shield(read(root));

    assertThat(shield.mass()).isEqualTo(new P4kSourced<>(120.0, ENCRYPTED));
    assertThat(shield.size().origin()).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aMarkerP4kxCannotProve_isReadEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    cell(P4kReducedRecords.attachment(root, P4kTestCatalogues.SHIELD), "size").putNull(MARKER);
    cell(P4kReducedRecords.manufacturer(root, GODI), "code").put(MARKER, "unknown");

    P4kCatalogue catalogue = read(root);

    assertThat(shield(catalogue).size()).isEqualTo(new P4kSourced<>(1, ENCRYPTED));
    assertThat(godi(catalogue).code()).isEqualTo(new P4kSourced<>("GODI", ENCRYPTED));
  }

  @Test
  void anEncryptedTextRow_orTextId_makesTheTextEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode text =
        P4kReducedRecords.row(root, P4kReducedRecords.PUBLIC_NAMES, "id", SHIELD_NAME_ID);
    cell(text, "key").put(MARKER, true);
    cell(P4kReducedRecords.itemLocalization(root, P4kTestCatalogues.SHIELD), "description")
        .put(MARKER, true);

    P4kItemDto shield = shield(read(root));

    assertThat(Objects.requireNonNull(shield.name()).origin()).isEqualTo(ENCRYPTED);
    assertThat(Objects.requireNonNull(shield.description()).origin()).isEqualTo(ENCRYPTED);
  }

  @Test
  void anEncryptedStatRow_makesOnlyTheValuesReadFromItEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode durability =
        P4kReducedRecords.row(root, DURABILITY, "ownerGuid", P4kTestCatalogues.SHIELD.toString());
    cell(durability, "componentOrdinal").put(MARKER, true);

    P4kItemStats stats = Objects.requireNonNull(shield(read(root)).stats());

    assertThat(stats.origin()).isEqualTo(ENCRYPTED);
    assertThat(stats.originOf(P4kStatSource.DURABILITY)).isEqualTo(ENCRYPTED);
    assertThat(stats.originOf(P4kStatSource.SHIELD)).isEqualTo(UNENCRYPTED);
    assertThat(P4kItemStatExtractor.read(stats, P4kRecordCorrections.NONE).origins())
        .containsEntry(BlueprintStatProperty.HEALTH_MAX_HEALTH, ENCRYPTED)
        .containsEntry(BlueprintStatProperty.SHIELD_MAX_HEALTH, UNENCRYPTED);
  }

  @Test
  void theFixtureTitan_carriesTheOriginOfEachValue() {
    P4kShipDto titan = titan(read(P4kTestCatalogues.tree()));

    assertThat(titan.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(Objects.requireNonNull(titan.name()).origin()).isEqualTo(UNENCRYPTED);
    assertThat(Objects.requireNonNull(titan.role()).origin()).isEqualTo(UNENCRYPTED);
    assertThat(titan.manufacturerGuid()).isEqualTo(new P4kSourced<>(AEGS.toString(), UNENCRYPTED));
    assertThat(titan.crewSize().origin()).isEqualTo(UNENCRYPTED);
    assertThat(titan.size().origin()).isEqualTo(UNENCRYPTED);
    assertThat(titan.mass().origin()).isEqualTo(ENCRYPTED);
    assertThat(titan.hullHealth().origin()).isEqualTo(ENCRYPTED);
    assertThat(titan.vehicleKind()).isEqualTo(new P4kSourced<>("spaceship", ENCRYPTED));
    assertThat(titan.cargoScu()).isEqualTo(new P4kSourced<>(8.0, ENCRYPTED));
    assertThat(titan.insurance().restoreOnClaim()).isEqualTo(new P4kSourced<>(true, UNENCRYPTED));
  }

  @Test
  void oneEncryptedInsuranceCell_makesTheWholeInsuranceEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    JsonNode insurance =
        P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP).get("insurance");
    JsonNode params = insurance.path("value").path("shipInsuranceParams").path("value");
    ((ObjectNode) params.get("expediteFee")).put(MARKER, true);

    P4kShipInsurance read = titan(read(root)).insurance();

    assertThat(read.expediteFee()).isEqualTo(new P4kSourced<>(2343L, ENCRYPTED));
    assertThat(read.restoreOnClaim()).isEqualTo(new P4kSourced<>(true, ENCRYPTED));
  }

  @Test
  void anInsuranceNobodyCanRead_makesEachOfItsFactsUnreadable() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP).put("insurance", 5);

    P4kShipInsurance read = titan(read(root)).insurance();

    assertThat(read.restoreOnClaim().gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(read.shipEntityClassName().gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(read.expediteFee().gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @NotNull
  private P4kCatalogue read(@NotNull ObjectNode root) {
    return reader.read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  @NotNull
  private static P4kItemDto shield(@NotNull P4kCatalogue catalogue) {
    return catalogue.items().stream()
        .filter(item -> P4kTestCatalogues.SHIELD.toString().equals(item.guid()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static P4kShipDto titan(@NotNull P4kCatalogue catalogue) {
    return catalogue.ships().stream()
        .filter(ship -> P4kTestCatalogues.PLAYER_SHIP.toString().equals(ship.guid()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static P4kManufacturerDto godi(@NotNull P4kCatalogue catalogue) {
    return catalogue.manufacturers().stream()
        .filter(manufacturer -> GODI.toString().equals(manufacturer.guid()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static ObjectNode cell(@NotNull ObjectNode holder, @NotNull String field) {
    return (ObjectNode) holder.get(field);
  }
}
