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

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * A name, a description or another value of a record that cannot be read is reported, for a stored
 * record and for one the run creates, and leaves the stored value (REQ-P4K-003).
 */
@SpringBootTest
@Transactional
class P4kUnreadableTextImportTest {

  private static final String UNREADABLE = "unreadable";

  /** The fixture's VGL, which makes one of its items. */
  private static final UUID VGL = UUID.fromString("0e6d8f1b-ebb8-4773-8ca4-f25d737c8709");

  private static final UUID OBJECT = UUID.fromString("0007b9e3-a737-4bf5-b937-9cd3c6263fbe");
  private static final UUID CATEGORY = UUID.fromString("0c11afd4-2287-43fb-8da9-1b6673ac8e1b");
  private static final UUID GROUP = UUID.fromString("0f000000-0000-4000-8000-00000000c012");

  /** A cell of a record that feeds a column. */
  private enum Cell {
    SHIP_NAME("ship_type", P4kTestCatalogues.PLAYER_SHIP, "name", "name", P4kReducedRecords::ship),
    SHIP_DESCRIPTION(
        "ship_type",
        P4kTestCatalogues.PLAYER_SHIP,
        "description_en",
        "description",
        P4kReducedRecords::ship),
    OBJECT_NAME("starmap_object", OBJECT, "name", "name", Cell::starmapObject),
    OBJECT_DESCRIPTION("starmap_object", OBJECT, "description", "description", Cell::starmapObject),
    MANUFACTURER_CODE("manufacturer", VGL, "abbreviation", "code", P4kReducedRecords::manufacturer),
    MANUFACTURER_NAME(
        "manufacturer", VGL, "name", "name", P4kReducedRecords::manufacturerLocalization),
    MANUFACTURER_DESCRIPTION(
        "manufacturer",
        VGL,
        "description",
        "description",
        P4kReducedRecords::manufacturerLocalization),
    COMMODITY_NAME(
        "material",
        P4kTestCatalogues.ASLARITE,
        "name",
        "name",
        P4kReducedRecords::commodityPresentation),
    COMMODITY_DESCRIPTION(
        "material",
        P4kTestCatalogues.ASLARITE,
        "description",
        "description",
        P4kReducedRecords::commodityPresentation),
    COMMODITY_DENSITY(
        "material",
        P4kTestCatalogues.ASLARITE,
        "density_g_per_cc",
        "densityGramsPerCubicCentimetre",
        P4kReducedRecords::commodityPresentation),
    COMMODITY_GROUP(
        "material",
        P4kTestCatalogues.ASLARITE,
        "category_id",
        "typeGuid",
        P4kReducedRecords::commodityPresentation),
    ITEM_DESCRIPTION(
        "game_item",
        P4kTestCatalogues.SHIELD,
        "description_en",
        "description",
        P4kReducedRecords::itemLocalization),
    ITEM_NAME(
        "game_item", P4kTestCatalogues.SHIELD, "name", "name", P4kReducedRecords::itemLocalization),
    CATEGORY_NAME("blueprint_category", CATEGORY, "name", "name", Cell::category),
    GROUP_NAME("material_category", GROUP, "name", "name", Cell::group);

    private final String table;
    private final UUID guid;
    private final String column;
    private final String field;
    private final BiFunction<ObjectNode, UUID, ObjectNode> holder;

    Cell(
        @NotNull String table,
        @NotNull UUID guid,
        @NotNull String column,
        @NotNull String field,
        @NotNull BiFunction<ObjectNode, UUID, ObjectNode> holder) {
      this.table = table;
      this.guid = guid;
      this.column = column;
      this.field = field;
      this.holder = holder;
    }

    @NotNull
    private static ObjectNode starmapObject(@NotNull ObjectNode root, @NotNull UUID guid) {
      return P4kReducedRecords.row(
          root, P4kReducedRecords.STARMAP_OBJECTS, "guid", guid.toString());
    }

    @NotNull
    private static ObjectNode category(@NotNull ObjectNode root, @NotNull UUID guid) {
      return P4kReducedRecords.row(
          root, "definitions.blueprintCategories", "guid", guid.toString());
    }

    @NotNull
    private static ObjectNode group(@NotNull ObjectNode root, @NotNull UUID guid) {
      return P4kReducedRecords.row(
          root, P4kReducedRecords.RESOURCE_GROUPS, "guid", guid.toString());
    }

    /** Makes the cell unreadable. */
    private void hide(@NotNull ObjectNode root) {
      holder.apply(root, guid).set(field, P4kCells.withState(UNREADABLE));
    }
  }

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  private P4kImportRuns runs;

  @BeforeEach
  void setUp() {
    runs = new P4kImportRuns(service, jobRepository);
  }

  @ParameterizedTest
  @EnumSource(Cell.class)
  void aStoredValueStays_andIsReportedOnce_whenItsCellCannotBeRead(@NotNull Cell cell) {
    ObjectNode root = catalogue();
    runs.apply(P4kTestCatalogues.bytes(root), true);
    final List<String> before = values(cell);
    cell.hide(root);

    assertReported(root, cell);

    assertThat(before).hasSize(1);
    assertThat(values(cell)).isEqualTo(before);
  }

  @ParameterizedTest
  @EnumSource(Cell.class)
  void aRecordWithoutARow_reportsTheCellItCannotRead(@NotNull Cell cell) {
    ObjectNode root = catalogue();
    cell.hide(root);

    assertReported(root, cell);
  }

  /** The fixture with a commodity of a group of its own. */
  @NotNull
  private static ObjectNode catalogue() {
    ObjectNode root = P4kTestCatalogues.tree();
    P4kCommodityFixtures.resourceGroup(root, GROUP, "KrtGroup", "Krt Group");
    P4kReducedRecords.commodityPresentation(root, P4kTestCatalogues.ASLARITE)
        .put("typeGuid", GROUP.toString());
    return root;
  }

  @NotNull
  private List<String> values(@NotNull Cell cell) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT %s::text FROM %s WHERE p4k_uuid = ?".formatted(cell.column, cell.table),
        String.class,
        cell.guid);
  }

  private void assertReported(@NotNull ObjectNode root, @NotNull Cell cell) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    assertThat(unreadable(runs.previewWithReport(catalogue).changes(), cell.guid))
        .containsExactly(cell.column);

    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(unreadable(P4kImportRuns.report(changeRepository, runId), cell.guid))
        .containsExactly(cell.column);
  }

  @NotNull
  private static List<String> unreadable(
      @NotNull List<P4kImportChange> changes, @NotNull UUID guid) {
    return changes.stream()
        .filter(change -> guid.equals(change.getGuid()))
        .filter(change -> UNREADABLE.equals(change.getNewValue()))
        .map(P4kImportChange::getFieldName)
        .toList();
  }
}
