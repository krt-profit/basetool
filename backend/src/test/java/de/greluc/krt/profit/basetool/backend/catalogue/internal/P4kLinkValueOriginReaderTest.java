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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDefaultMounts;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kPaintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShopDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.util.Objects;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The reduced reader carries p4kx's origin of each value a link row is built from into the
 * catalogue, fail-closed (REQ-P4K-085): a paint's GUIDs from its {@code fieldOrigins}, a shop's
 * item GUIDs, an item's default mounts and a ship's {@code variantOf} from their cells.
 */
class P4kLinkValueOriginReaderTest {

  /** The live fixture's first paint, whose ship GUIDs are all marked encrypted. */
  private static final String PAINT = "0025926d-1659-44ad-9780-a9538a19a638";

  /** An item of the live fixture with default mounts on nine vehicles. */
  private static final UUID MOUNTED = UUID.fromString("00ab31a0-7de2-44f7-a567-7ff88fdbad49");

  /** A ship of the import fixture whose {@code variantOf} links the Hornet base. */
  private static final UUID VARIANT = UUID.fromString("0045b223-9bea-4ef5-a873-d1316830fe43");

  /** The base {@link #VARIANT} names. */
  private static final String VARIANT_BASE = "fb231ba1-dba1-4c9f-823a-746c772ae92f";

  /** The live fixture's only shop. */
  private static final String RESUPPLY = "CryAstro_Resupply_All";

  /** The marker p4kx writes on each sourced cell and in each {@code fieldOrigins} entry. */
  private static final String MARKER = "containsEncryptedSource";

  private final P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();

  @Test
  void aPaint_takesTheOriginOfEachGuidFromItsFieldOrigins() {
    P4kPaintDto paint = paint(read(P4kTestCatalogues.reducedTree()));

    assertThat(paint.itemOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(Objects.requireNonNull(paint.shipGuids().value()))
        .containsExactly(
            new P4kSourced<>("204a6ce4-1634-4f87-9955-04c70e44c8af", ENCRYPTED),
            new P4kSourced<>("8f262a17-633f-43d8-8689-ff345d723b24", ENCRYPTED),
            new P4kSourced<>("daddeefa-fef0-4146-b630-a33d6e8904d3", ENCRYPTED));
  }

  @Test
  void aPaintField_withoutAnOriginEntry_isEncrypted() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode origins =
        (ObjectNode)
            P4kReducedRecords.row(root, P4kReducedRecords.PAINTS, "itemGuid", PAINT)
                .get("fieldOrigins");
    origins.remove("/itemGuid");
    ((ObjectNode) origins.get("/shipGuids/1")).put(MARKER, false);

    P4kPaintDto paint = paint(read(root));

    assertThat(paint.itemOrigin()).isEqualTo(ENCRYPTED);
    assertThat(Objects.requireNonNull(paint.shipGuids().value()))
        .extracting(P4kSourced::origin)
        .containsExactly(ENCRYPTED, UNENCRYPTED, ENCRYPTED);
  }

  @Test
  void aShopsItemGuids_carryTheOriginOfTheirOwnCells() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ObjectNode row = P4kReducedRecords.row(root, P4kReducedRecords.SHOPS, "registryName", RESUPPLY);
    ((ObjectNode) ((ArrayNode) row.get("itemGuids").get("value")).get(2)).put(MARKER, false);

    P4kShopDto shop =
        read(root).shops().stream()
            .filter(candidate -> RESUPPLY.equals(candidate.registryName().value()))
            .findFirst()
            .orElseThrow();

    assertThat(Objects.requireNonNull(shop.itemGuids().value()))
        .containsExactly(
            new P4kSourced<>("6d14787a-8e7d-4595-b80c-ae6f85450b79", ENCRYPTED),
            new P4kSourced<>("d86099d1-e57e-4e73-b966-534c9410f04e", ENCRYPTED),
            new P4kSourced<>("e39c7a65-a67e-4086-a71c-7635bdff7759", UNENCRYPTED));
  }

  @Test
  void anItemsDefaultMounts_takeTheOriginOfTheirCell() {
    ObjectNode root = P4kTestCatalogues.reducedTree();

    assertThat(mounts(read(root)).origin()).isEqualTo(ENCRYPTED);

    ((ObjectNode) P4kReducedRecords.item(root, MOUNTED).get(P4kDefaultMounts.FIELD))
        .put(MARKER, false);

    assertThat(mounts(read(root)).origin()).isEqualTo(UNENCRYPTED);
  }

  @Test
  void aVariantOf_carriesTheOriginOfItsGuidCell() {
    ObjectNode root = P4kTestCatalogues.tree();

    assertThat(ship(read(root)).variantOf()).isEqualTo(new P4kSourced<>(VARIANT_BASE, UNENCRYPTED));

    ((ObjectNode) P4kReducedRecords.ship(root, VARIANT).get("variantOf").get("value").get("guid"))
        .put(MARKER, true);

    assertThat(ship(read(root)).variantOf()).isEqualTo(new P4kSourced<>(VARIANT_BASE, ENCRYPTED));
  }

  @NotNull
  private P4kCatalogue read(@NotNull ObjectNode root) {
    return reader.read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  @NotNull
  private static P4kPaintDto paint(@NotNull P4kCatalogue catalogue) {
    return catalogue.paints().stream()
        .filter(paint -> PAINT.equals(paint.itemGuid()))
        .findFirst()
        .orElseThrow();
  }

  @NotNull
  private static P4kDefaultMounts mounts(@NotNull P4kCatalogue catalogue) {
    P4kItemDto item =
        catalogue.items().stream()
            .filter(candidate -> MOUNTED.toString().equals(candidate.guid()))
            .findFirst()
            .orElseThrow();
    return Objects.requireNonNull(item.defaultMounts());
  }

  @NotNull
  private static P4kShipDto ship(@NotNull P4kCatalogue catalogue) {
    return catalogue.ships().stream()
        .filter(ship -> VARIANT.toString().equals(ship.guid()))
        .findFirst()
        .orElseThrow();
  }
}
