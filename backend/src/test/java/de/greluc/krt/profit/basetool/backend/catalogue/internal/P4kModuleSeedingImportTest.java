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

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A named ship module that a slot of a player ship takes is created although the catalogue does not
 * say whether a player can obtain it (REQ-P4K-009).
 */
@SpringBootTest
@Transactional
class P4kModuleSeedingImportTest {

  /** The fixture's seat access, which the tests turn into a module: named, no playability. */
  private static final UUID MODULE = UUID.fromString("000ec670-7acc-4771-b567-7c939d2a80c0");

  /** A port of the fixture's player ship that is neither fixed nor hidden. */
  private static final String SLOT = "hardpoint_paint";

  @Autowired private P4kImportService imports;
  @Autowired private P4kImportJobRepository jobs;
  @Autowired private P4kReviewCaseRepository cases;
  @Autowired private P4kImportChangeRepository changes;
  @Autowired private GameItemRepository items;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(imports, jobs);
  }

  @Test
  void aNamedModuleThatFitsASlotOfAPlayerShip_isCreatedWithoutACase() {
    UUID runId = runs.apply(catalogue(_ -> {}), true).runId();

    assertThat(items.findByP4kUuid(MODULE))
        .get()
        .extracting(GameItem::getP4kType)
        .isEqualTo("Module");
    assertThat(hasCase()).isFalse();
    assertThat(P4kImportRuns.report(changes, runId))
        .anyMatch(change ->
            change.getChangeType() == P4kChangeType.ADDED && MODULE.equals(change.getGuid()));
  }

  @Test
  void aPreviewCountsTheModuleItWouldCreate() {
    assertThat(runs.previewWithReport(catalogue(_ -> {})).changes())
        .anyMatch(change ->
            change.getChangeType() == P4kChangeType.ADDED && MODULE.equals(change.getGuid()));
    assertThat(items.findByP4kUuid(MODULE)).isEmpty();
  }

  @Test
  void aLaterRun_keepsTheCreatedModuleShown_evenWhenItDoesNotStateEveryLoadout() {
    runs.apply(catalogue(_ -> {}), true);
    runs.apply(catalogue(_ -> {}), false);
    runs.apply(
        catalogue(root -> {
          P4kReducedRecords.partial(root, P4kReducedRecords.LOADOUTS);
          slot(root).putArray("types");
        }),
        false);

    assertThat(items.findByP4kUuid(MODULE)).get().extracting(GameItem::getP4kHiddenAt).isNull();
    assertThat(hasCase()).isFalse();
  }

  @ParameterizedTest
  @MethodSource("catalogueThatLeavesTheModuleOpen")
  void aStoredModuleTheCatalogueDoesNotDecideOn_staysShown_withoutACase(
      @NotNull Consumer<ObjectNode> change) {
    runs.apply(catalogue(_ -> {}), true);

    runs.apply(catalogue(change), true);

    assertThat(items.findByP4kUuid(MODULE)).get().extracting(GameItem::getP4kHiddenAt).isNull();
    assertThat(hasCase()).isFalse();
  }

  private static @NotNull Stream<Consumer<ObjectNode>> catalogueThatLeavesTheModuleOpen() {
    return Stream.of(
        root -> slot(root).put("types", 5),
        root ->
            P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP)
                .put("playability", "somewhere"),
        root -> P4kReducedRecords.item(root, MODULE).put("playability", "somewhere"),
        root -> P4kReducedRecords.attachment(root, MODULE).put("itemType", 5),
        root -> P4kReducedRecords.itemLocalization(root, MODULE).put("name", 5));
  }

  @ParameterizedTest
  @ValueSource(strings = {"mission", "ai"})
  void aModuleOfTheMissionsOrTheAi_isOnlyCounted(String playability) {
    assertOnlyCounted(root -> P4kReducedRecords.item(root, MODULE).put("playability", playability));
  }

  @Test
  void aModuleWithoutAUsableName_isOnlyCounted() {
    assertOnlyCounted(root -> P4kReducedRecords.itemName(root, MODULE, "PLACEHOLDER - Module"));
  }

  @Test
  void aModuleOfAnotherSize_isOnlyCounted() {
    assertOnlyCounted(root -> P4kReducedRecords.attachment(root, MODULE).put("size", 5));
  }

  @Test
  void aModuleThatFitsOnlyAFixedSlot_isOnlyCounted_evenAsItsFactoryPart() {
    assertOnlyCounted(root -> {
      ((ObjectNode) slot(root).get("mountFlags").get("value")).put("editability", "uneditable");
      slot(root).put("itemGuid", MODULE.toString());
    });
  }

  @Test
  void aModuleThatFitsOnlyAShipNoPlayerOwns_isOnlyCounted() {
    assertOnlyCounted(root ->
        P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP).put("playability", "special"));
  }

  @Test
  void anItemOfAnotherType_isOnlyCounted() {
    assertOnlyCounted(root -> {
      P4kReducedRecords.attachment(root, MODULE).put("itemType", "SeatAccess");
      types(root, "SeatAccess");
    });
  }

  /**
   * Checks that a run that creates items neither creates nor reviews the module.
   *
   * @param change what the catalogue states otherwise
   */
  private void assertOnlyCounted(@NotNull Consumer<ObjectNode> change) {
    UUID runId = runs.apply(catalogue(change), true).runId();

    assertThat(items.findByP4kUuid(MODULE)).isEmpty();
    assertThat(hasCase()).isFalse();
    assertThat(P4kImportRuns.report(changes, runId))
        .anyMatch(
            row -> row.getChangeType() == P4kChangeType.UNMATCHED && MODULE.equals(row.getGuid()));
  }

  /**
   * Builds a catalogue whose player ship has a slot for the module.
   *
   * @param change what the test states otherwise
   * @return the catalogue file
   */
  private static byte @NotNull [] catalogue(@NotNull Consumer<ObjectNode> change) {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.attachment(root, MODULE).put("itemType", "Module").put("size", 1);
    types(root, "Module");
    slot(root).putArray("requiredTags");
    change.accept(root);
    return P4kTestCatalogues.bytes(root);
  }

  /**
   * Finds the slot of the player ship.
   *
   * @param root the envelope
   * @return the port
   */
  private static @NotNull ObjectNode slot(@NotNull ObjectNode root) {
    return P4kReducedRecords.port(
        P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP), SLOT);
  }

  /**
   * Sets the one item type the slot takes.
   *
   * @param root the envelope
   * @param type the type
   */
  private static void types(@NotNull ObjectNode root, @NotNull String type) {
    ArrayNode types = slot(root).putArray("types");
    types.addObject().put("type", type).putArray("subTypes");
  }

  private boolean hasCase() {
    return cases.findAll().stream()
        .anyMatch(review -> review.getKind() == P4kKind.ITEM && MODULE.equals(review.getGuid()));
  }
}
