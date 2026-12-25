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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kDismantleProcessDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.ByteArrayInputStream;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.node.ObjectNode;

/**
 * The reduced reader carries p4kx's {@code containsEncryptedSource} marker of each blueprint value,
 * of its tiers, of the dismantle process and of the crafting globals into the catalogue's origins,
 * fail-closed (REQ-P4K-085).
 */
class P4kBlueprintValueOriginReaderTest {

  /** The fixture's light-armour blueprint. */
  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  /** The blueprint category {@code FPSArmours}. */
  private static final UUID FPS_ARMOURS = UUID.fromString("35b0267e-cce0-46cc-a3ec-250271fe2ef3");

  /** The dismantle process {@code GlobalGenericDismantle}. */
  private static final UUID DISMANTLE = UUID.fromString("f4e2e342-a389-47c9-82be-f35824c570de");

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  /** The dismantle processes. */
  private static final String PROCESSES = "definitions.dismantleProcesses";

  /** The crafting globals. */
  private static final String GLOBAL = "configurations.craftingGlobal";

  private final P4kReducedCatalogueReader reader = P4kTestCatalogues.reader();

  @Test
  void theFixtureBlueprint_carriesTheOriginOfEachValue() {
    P4kCatalogue catalogue = read(P4kTestCatalogues.tree());
    P4kBlueprintDto arms = arms(catalogue);

    assertThat(arms.identityOrigin()).isEqualTo(UNENCRYPTED);
    assertThat(arms.categoryGuid())
        .isEqualTo(new P4kSourced<>(FPS_ARMOURS.toString(), UNENCRYPTED));
    assertThat(arms.producedItemGuid().origin()).isEqualTo(UNENCRYPTED);
    assertThat(arms.craftTimeSeconds()).isEqualTo(new P4kSourced<>(120, UNENCRYPTED));
    assertThat(arms.defaultAvailable()).isEqualTo(new P4kSourced<>(false, UNENCRYPTED));
    assertThat(arms.dismantle().value()).isNotNull();
    assertThat(arms.dismantle().origin()).isEqualTo(UNENCRYPTED);
    assertThat(arms.tiers()).isNotEmpty();
    assertThat(arms.tiers().getFirst().origin()).isEqualTo(UNENCRYPTED);
    P4kDismantleProcessDto process = catalogue.crafting().dismantleProcesses().get(DISMANTLE);
    assertThat(process.efficiency()).isEqualTo(new P4kSourced<>(0.5, UNENCRYPTED));
    assertThat(process.timeSeconds()).isEqualTo(new P4kSourced<>(15, UNENCRYPTED));
    assertThat(catalogue.crafting().dismantleExcludedResources().origin()).isEqualTo(UNENCRYPTED);
  }

  @Test
  void anEncryptedCost_makesItsTierEncrypted_andLeavesTheCraftTime() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode tier = P4kReducedRecords.blueprintTiers(root, ARMS).getFirst();
    ObjectNode casing = P4kReducedRecords.cost(tier, 0, 0);
    ((ObjectNode) P4kReducedRecords.meaning(casing).get("quantityScu")).put(MARKER, true);

    P4kBlueprintDto arms = arms(read(root));

    assertThat(arms.tiers()).isNotEmpty();
    assertThat(arms.tiers().getFirst().origin()).isEqualTo(ENCRYPTED);
    assertThat(arms.craftTimeSeconds()).isEqualTo(new P4kSourced<>(120, UNENCRYPTED));
  }

  @Test
  void anEncryptedPresentationCell_makesOnlyItsValueEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode presentation = P4kReducedRecords.blueprintPresentation(root, ARMS);
    ((ObjectNode) presentation.get("defaultAvailable")).put(MARKER, true);
    ((ObjectNode) presentation.get("dismantle")).put(MARKER, true);

    P4kBlueprintDto arms = arms(read(root));

    assertThat(arms.defaultAvailable()).isEqualTo(new P4kSourced<>(false, ENCRYPTED));
    assertThat(arms.dismantle().value()).isNotNull();
    assertThat(arms.dismantle().origin()).isEqualTo(ENCRYPTED);
    assertThat(arms.categoryGuid().origin()).isEqualTo(UNENCRYPTED);
    assertThat(arms.producedItemGuid().origin()).isEqualTo(UNENCRYPTED);
  }

  @Test
  void anEncryptedEfficiency_makesOnlyTheEfficiencyEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode process = P4kReducedRecords.row(root, PROCESSES, "guid", DISMANTLE.toString());
    ObjectNode data =
        (ObjectNode)
            P4kReducedRecords.value(
                P4kReducedRecords.value(process.get("blueprint")).get("processSpecificData"));
    ((ObjectNode) data.get("efficiency")).put(MARKER, true);

    P4kDismantleProcessDto read = read(root).crafting().dismantleProcesses().get(DISMANTLE);

    assertThat(read.efficiency()).isEqualTo(new P4kSourced<>(0.5, ENCRYPTED));
    assertThat(read.timeSeconds()).isEqualTo(new P4kSourced<>(15, UNENCRYPTED));
  }

  @Test
  void anEncryptedExclusionList_makesTheExclusionEncrypted() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode global = (ObjectNode) P4kReducedRecords.rows(root, GLOBAL).get(0);
    ((ObjectNode) global.get("dismantleBlacklistResources")).put(MARKER, true);

    assertThat(read(root).crafting().dismantleExcludedResources().origin()).isEqualTo(ENCRYPTED);
  }

  @NotNull
  private P4kCatalogue read(@NotNull ObjectNode root) {
    return reader.read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  @NotNull
  private static P4kBlueprintDto arms(@NotNull P4kCatalogue catalogue) {
    return catalogue.blueprints().stream()
        .filter(blueprint -> ARMS.equals(blueprint.parsedGuid()))
        .findFirst()
        .orElseThrow();
  }
}
