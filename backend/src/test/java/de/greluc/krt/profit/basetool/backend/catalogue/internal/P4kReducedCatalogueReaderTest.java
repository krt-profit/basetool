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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormat;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import java.io.ByteArrayInputStream;
import java.util.Arrays;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The format dispatcher and the head of the reduced catalogue: which reader a file goes to, and
 * which kinds a reduced export lists completely (REQ-P4K-001, REQ-P4K-003).
 */
class P4kReducedCatalogueReaderTest {

  private final P4kCatalogueReaders readers = P4kTestCatalogues.readers();

  @NotNull
  private P4kCatalogueHead head(@NotNull JsonNode root) {
    return readers.readHead(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)));
  }

  @NotNull
  private P4kCatalogue read(@NotNull JsonNode root) {
    return readers.read(new ByteArrayInputStream(P4kTestCatalogues.bytes(root)), Long.MAX_VALUE);
  }

  /**
   * Sets the selection of one dataset in the reduced fixture's completeness rows.
   *
   * @param root the reduced fixture
   * @param path the dataset path
   * @param selection the selection
   * @return the root
   */
  @NotNull
  private static ObjectNode withSelection(
      @NotNull ObjectNode root, @NotNull String path, @NotNull String selection) {
    boolean found = false;
    for (JsonNode row : root.get("catalog").get("completeness")) {
      if (path.equals(row.get("path").stringValue())) {
        ((ObjectNode) row).put("selection", selection);
        found = true;
      }
    }
    assertThat(found).as(path).isTrue();
    return root;
  }

  @Test
  void eachFormat_goesToItsReader() {
    assertThat(head(P4kTestCatalogues.tree()).format()).isEqualTo(P4kCatalogueFormat.CATALOGUE_V2);
    assertThat(head(P4kTestCatalogues.reducedTree()).format())
        .isEqualTo(P4kCatalogueFormat.REDUCED_V1);
  }

  @Test
  void anEnvelopeWhoseFormatIsNotItsFirstField_isNoCatalogue() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    JsonNode format = root.remove("format");
    root.set("format", format);

    assertThat(head(root).format()).isNull();
  }

  @Test
  void aCompleteReducedExport_listsEveryKindCompletely() {
    P4kCatalogueHead head = read(P4kTestCatalogues.reducedTree()).head();

    assertThat(head.exportComplete()).isTrue();
    assertThat(P4kKind.values())
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isTrue());
    assertThat(head.isComplete(P4kCatalogue.LOADOUTS)).isTrue();
    assertThat(head.isComplete(P4kCatalogue.PAINTS)).isTrue();
    assertThat(head.isComplete(P4kCatalogue.RESOURCE_TYPES)).isTrue();
  }

  @Test
  void aRestrictedSelection_makesOnlyTheKindsBuiltFromItPartial() {
    ObjectNode root =
        withSelection(P4kTestCatalogues.reducedTree(), "configurations.weaponActions", "explicit");

    P4kCatalogueHead head = read(root).head();

    assertThat(head.isComplete(P4kKind.ITEM)).isFalse();
    assertThat(Arrays.stream(P4kKind.values()).filter(kind -> kind != P4kKind.ITEM))
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isTrue());
  }

  @Test
  void theLoadoutsOfShipAndVehicleRoots_areComplete_anyOtherRestrictionIsNot() {
    assertThat(
            read(withSelection(P4kTestCatalogues.reducedTree(), "loadouts", "shipAndVehicleRoots"))
                .head()
                .isComplete(P4kCatalogue.LOADOUTS))
        .isTrue();
    assertThat(
            read(withSelection(P4kTestCatalogues.reducedTree(), "loadouts", "explicit"))
                .head()
                .isComplete(P4kCatalogue.LOADOUTS))
        .isFalse();
  }

  @Test
  void anIncompleteExport_listsNoKindCompletely() {
    ObjectNode root = P4kTestCatalogues.reducedTree();
    ((ObjectNode) root.get("catalog").get("source")).put("encryptedEntriesUnread", 1);

    P4kCatalogueHead head = read(root).head();

    assertThat(head.exportComplete()).isFalse();
    assertThat(P4kKind.values())
        .allSatisfy(kind -> assertThat(head.isComplete(kind)).as(kind.name()).isFalse());
  }
}
