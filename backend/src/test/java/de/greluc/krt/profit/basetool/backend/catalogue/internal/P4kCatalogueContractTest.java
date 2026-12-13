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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormat;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kClosedSet;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemPlayability;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipPlayability;
import java.io.ByteArrayInputStream;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The import reads the contract's additive rules and nothing of the old formats (REQ-P4K-003). */
class P4kCatalogueContractTest {

  private P4kCatalogue read(byte[] bytes) {
    return P4kTestCatalogues.reader().read(new ByteArrayInputStream(bytes), Long.MAX_VALUE);
  }

  @Test
  void theFixtureHead_isALiveCatalogueOfTheReducedFormat() {
    P4kCatalogue catalogue = read(P4kTestCatalogues.fixtureBytes());

    assertThat(catalogue.head().format()).isEqualTo(P4kCatalogueFormat.REDUCED_V1);
    assertThat(catalogue.head().source().channel()).isEqualTo("LIVE");
    assertThat(catalogue.head().build().changeNumber()).isEqualTo(P4kTestCatalogues.CHANGE_NUMBER);
  }

  @Test
  void anExtraDatasetAndExtraFieldsOnEveryRow_readLikeWithout() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode catalog = P4kReducedRecords.catalog(root);
    catalog.putObject("futureFamily").putArray("futureDataset").addObject().put("guid", "x");
    ((ObjectNode) catalog.get("source")).put("futureField", 1);
    for (String path :
        List.of(
            P4kReducedRecords.ITEMS,
            P4kReducedRecords.ITEM_DEFINITIONS,
            P4kReducedRecords.SHIPS,
            P4kReducedRecords.MANUFACTURERS,
            P4kReducedRecords.COMMODITIES,
            P4kReducedRecords.BLUEPRINTS,
            P4kReducedRecords.STARMAP_OBJECTS)) {
      for (JsonNode row : P4kReducedRecords.rows(root, path)) {
        ((ObjectNode) row).putObject("futureField").put("nested", true);
      }
    }
    for (String table : List.of(P4kReducedRecords.PUBLIC_NAMES, P4kReducedRecords.GAME_TEXTS)) {
      for (JsonNode row : P4kReducedRecords.rows(root, table)) {
        ((ObjectNode) P4kReducedRecords.value(row.get("translations")))
            .putObject("fr")
            .put("displayText", "nom");
      }
    }

    assertThat(read(P4kTestCatalogues.bytes(root)))
        .isEqualTo(read(P4kTestCatalogues.fixtureBytes()));
  }

  @Test
  void anUnknownClosedSetValue_readsAsNull() {
    assertThat(P4kClosedSet.parse(P4kItemPlayability.class, "crew")).isNull();
    assertThat(P4kClosedSet.isUnknown(P4kItemPlayability.class, "crew")).isTrue();
    assertThat(P4kClosedSet.isUnknown(P4kItemPlayability.class, null)).isFalse();
    assertThat(P4kClosedSet.parse(P4kShipPlayability.class, "ai")).isEqualTo(P4kShipPlayability.AI);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogDto",
        "de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kIngredientDto",
        "de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueReader",
        "de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCatalogueReaders"
      })
  void noReaderOfAnOldFormatRemains(String className) {
    assertThatThrownBy(() -> Class.forName(className)).isInstanceOf(ClassNotFoundException.class);
  }
}
