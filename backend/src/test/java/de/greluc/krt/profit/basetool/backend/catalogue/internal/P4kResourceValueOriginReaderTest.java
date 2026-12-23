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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintCategoryDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCommodityDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kRecord;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceGroupDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kResourceTypeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/**
 * The reduced reader carries p4kx's {@code containsEncryptedSource} marker of each commodity,
 * resource-group, resource-type and blueprint-category value into the catalogue's origins,
 * fail-closed (REQ-P4K-085).
 */
class P4kResourceValueOriginReaderTest {

  /** The fixture's Borase. */
  private static final UUID BORASE = UUID.fromString("001c7bc6-2bb6-4f66-a8ef-a1c63e80ffc5");

  /** The resource group {@code Metal}, a top-level group. */
  private static final UUID METAL = UUID.fromString("9b28b2e4-7df3-43f3-a69a-d82b119e25bf");

  /** The resource group {@code UnrefinedOres}, a placeholder name under {@link #METAL}. */
  private static final UUID UNREFINED_ORES =
      UUID.fromString("36623177-cbc4-48a2-b95e-f893a861ca42");

  /** The resource type {@code Ouratite}, listed by one group. */
  private static final UUID OURATITE = UUID.fromString("989f9b73-f636-4f35-a81d-579dcbe3f0ab");

  /** The blueprint category {@code FPSArmours}. */
  private static final UUID FPS_ARMOURS = UUID.fromString("35b0267e-cce0-46cc-a3ec-250271fe2ef3");

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  private final P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();

  @Test
  void theFixtureBorase_carriesTheOriginOfEachValue() {
    P4kCommodityDto borase = find(read(P4kTestCatalogues.tree()).commodities(), BORASE);

    assertThat(borase.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(borase.displayName()).isEqualTo("Borase");
    assertThat(borase.displayNameOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(borase.typeGuid()).isEqualTo(new P4kSourced<>(METAL.toString(), UNENCRYPTED));
    assertThat(borase.subtypeGuid().origin()).isEqualTo(UNENCRYPTED);
    assertThat(borase.densityGramsPerCubicCentimetre())
        .isEqualTo(new P4kSourced<>(1.0, UNENCRYPTED));
    assertThat(borase.refinedSubtypeGuid()).isEqualTo(P4kSourced.absent());
  }

  @Test
  void anEncryptedDensity_makesOnlyTheDensityEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode presentation = P4kReducedRecords.commodityPresentation(root, BORASE);
    ((ObjectNode) presentation.get("densityGramsPerCubicCentimetre")).put(MARKER, true);

    P4kCommodityDto borase = find(read(root).commodities(), BORASE);

    assertThat(borase.densityGramsPerCubicCentimetre()).isEqualTo(new P4kSourced<>(1.0, ENCRYPTED));
    assertThat(borase.typeGuid().origin()).isEqualTo(UNENCRYPTED);
  }

  @Test
  void theFixtureGroups_carryTheOriginOfTheirParentAndOfTheClassNameStandingInForAName() {
    List<P4kResourceGroupDto> groups = read(P4kTestCatalogues.reducedTree()).resourceGroups();
    P4kResourceGroupDto ores = find(groups, UNREFINED_ORES);

    assertThat(ores.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(ores.displayName()).isEqualTo("UnrefinedOres");
    assertThat(ores.displayNameOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(ores.parentGuid()).isEqualTo(new P4kSourced<>(METAL.toString(), UNENCRYPTED));
    assertThat(find(groups, METAL).parentGuid()).isEqualTo(P4kSourced.absent());
  }

  @Test
  void anEncryptedParentGuid_makesTheParentEncrypted() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode)
            P4kReducedRecords.resourceGroupParent(root, UNREFINED_ORES)
                .get("parent")
                .get("value")
                .get("guid"))
        .put(MARKER, true);

    assertThat(find(read(root).resourceGroups(), UNREFINED_ORES).parentGuid())
        .isEqualTo(new P4kSourced<>(METAL.toString(), ENCRYPTED));
  }

  @Test
  void aResourceTypesGroupList_carriesTheStrictestOriginOfItsCells() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    P4kResourceTypeDto ouratite = find(read(root).resourceTypes(), OURATITE);
    assertThat(ouratite.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(ouratite.groupGuids().origin()).isEqualTo(UNENCRYPTED);

    ObjectNode type =
        P4kReducedRecords.row(root, "definitions.resourceTypes", "guid", OURATITE.toString());
    ((ObjectNode) type.get("groupGuids")).put(MARKER, true);

    assertThat(find(read(root).resourceTypes(), OURATITE).groupGuids().origin())
        .isEqualTo(ENCRYPTED);
  }

  @Test
  void aCategory_carriesTheOriginOfItsIdentity() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    assertThat(find(read(root).blueprintCategories(), FPS_ARMOURS).identityOrigin())
        .isEqualTo(UNENCRYPTED);

    ObjectNode category =
        P4kReducedRecords.row(
            root, "definitions.blueprintCategories", "guid", FPS_ARMOURS.toString());
    ((ObjectNode) category.get("className")).put(MARKER, true);

    P4kBlueprintCategoryDto encrypted = find(read(root).blueprintCategories(), FPS_ARMOURS);
    assertThat(encrypted.identityOrigin()).isEqualTo(ENCRYPTED);
    assertThat(encrypted.className()).isEqualTo("FPSArmours");
  }

  @NotNull
  private P4kCatalogue read(@NotNull ObjectNode root) {
    return reader.read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  @NotNull
  private static <T extends P4kRecord> T find(@NotNull List<T> records, @NotNull UUID guid) {
    return records.stream()
        .filter(record -> guid.equals(record.parsedGuid()))
        .findFirst()
        .orElseThrow();
  }
}
