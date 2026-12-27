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
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * A text no column holds never ends a run (REQ-P4K-003): a record the run would create is stored
 * without it or, where the row needs it, not created; a list or a stored value stays. The report
 * names each.
 */
@SpringBootTest
@Transactional
class P4kOverlongValueImportTest {

  /** A text longer than every bounded column of the imported tables. */
  private static final String LONG = "x".repeat(600);

  private static final UUID NEW = UUID.fromString("0f000000-0000-4000-8000-00000000c001");
  private static final UUID TYPE = UUID.fromString("0f000000-0000-4000-8000-00000000c002");

  /** The fixture's VGL, which makes one of its items. */
  private static final UUID VGL = UUID.fromString("0e6d8f1b-ebb8-4773-8ca4-f25d737c8709");

  /** The fixture's light-armour blueprint, its category and a contract. */
  private static final UUID ARMS = UUID.fromString("0037f308-adfc-4c4e-994f-cd477e895aab");

  private static final UUID CATEGORY = UUID.fromString("0c11afd4-2287-43fb-8da9-1b6673ac8e1b");
  private static final UUID BATTAGLIA = UUID.fromString("b74ed677-1f03-4e8e-abed-8896d3bc0e2d");

  private static final String CONTRACTS = "projections.contracts";
  private static final String GUID = "guid";
  private static final String CLASS_NAME = "className";
  private static final String UNREADABLE = "unreadable";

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

  /** A record no row stands for, with a text its row cannot do without. */
  private enum Nameless {
    ITEM(
        "game_item",
        P4kTestCatalogues.SHIELD,
        "name",
        root -> P4kReducedRecords.itemName(root, P4kTestCatalogues.SHIELD, LONG)),
    SHIP(
        "ship_type",
        P4kTestCatalogues.PLAYER_SHIP,
        "name",
        root -> {
          ObjectNode ship = P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP);
          P4kReducedRecords.name(root, ship, "name", LONG, LONG);
        }),
    MANUFACTURER(
        "manufacturer",
        VGL,
        "abbreviation",
        root -> P4kReducedRecords.manufacturer(root, VGL).put("code", LONG)),
    COMMODITY(
        "material",
        P4kTestCatalogues.ASLARITE,
        "name",
        root ->
            P4kReducedRecords.translate(
                root,
                P4kReducedRecords.commodityPresentation(root, P4kTestCatalogues.ASLARITE),
                "name",
                "en",
                LONG)),
    RESOURCE_GROUP(
        "material_category",
        TYPE,
        "name",
        root -> {
          P4kCommodityFixtures.resourceGroup(root, TYPE, "KrtGroup", LONG);
          P4kCommodityFixtures.commodity(root, NEW, "krt_new", "Krt New", TYPE, TYPE);
        }),
    BLUEPRINT_CATEGORY(
        "blueprint_category",
        CATEGORY,
        "class_name",
        root ->
            P4kReducedRecords.row(
                    root, "definitions.blueprintCategories", GUID, CATEGORY.toString())
                .put(CLASS_NAME, LONG)),
    CONTRACT(
        "game_contract",
        BATTAGLIA,
        "debug_name",
        root ->
            P4kReducedRecords.row(root, CONTRACTS, GUID, BATTAGLIA.toString())
                .put("debugName", LONG)),
    REPUTATION_SCOPE(
        "reputation_scope",
        UUID.fromString("d1eb915e-95c8-43a7-b5c7-a612bb7a16c9"),
        "class_name",
        root ->
            P4kReducedRecords.row(
                    root,
                    "definitions.reputationScopes",
                    GUID,
                    "d1eb915e-95c8-43a7-b5c7-a612bb7a16c9")
                .put(CLASS_NAME, LONG));

    private final String table;
    private final UUID guid;
    private final String column;
    private final Consumer<ObjectNode> change;

    Nameless(
        @NotNull String table,
        @NotNull UUID guid,
        @NotNull String column,
        @NotNull Consumer<ObjectNode> change) {
      this.table = table;
      this.guid = guid;
      this.column = column;
      this.change = change;
    }
  }

  @ParameterizedTest
  @EnumSource(Nameless.class)
  void aRecordWithoutARow_isNotCreated_andIsReported_whenATextItNeedsIsTooLong(
      @NotNull Nameless record) {
    ObjectNode root = P4kTestCatalogues.tree();
    record.change.accept(root);

    assertReported(root, record.guid, record.column);

    assertThat(rows(record.table, record.guid)).isZero();
  }

  /** A record no row stands for, with a text its row can do without. */
  private enum Shortened {
    ITEM_TYPE(
        "game_item",
        P4kTestCatalogues.SHIELD,
        "p4k_type",
        root ->
            P4kReducedRecords.attachment(root, P4kTestCatalogues.SHIELD)
                .put("itemType", "t".repeat(200))),
    SHIP_CLASS(
        "ship_type",
        P4kTestCatalogues.PLAYER_SHIP,
        "class_name",
        root -> P4kReducedRecords.ship(root, P4kTestCatalogues.PLAYER_SHIP).put(CLASS_NAME, LONG)),
    STARMAP_OBJECT(
        "starmap_object",
        UUID.fromString("0007b9e3-a737-4bf5-b937-9cd3c6263fbe"),
        "class_name",
        root ->
            P4kReducedRecords.row(
                    root,
                    P4kReducedRecords.STARMAP_OBJECTS,
                    GUID,
                    "0007b9e3-a737-4bf5-b937-9cd3c6263fbe")
                .put(CLASS_NAME, LONG));

    private final String table;
    private final UUID guid;
    private final String column;
    private final Consumer<ObjectNode> change;

    Shortened(
        @NotNull String table,
        @NotNull UUID guid,
        @NotNull String column,
        @NotNull Consumer<ObjectNode> change) {
      this.table = table;
      this.guid = guid;
      this.column = column;
      this.change = change;
    }
  }

  @ParameterizedTest
  @EnumSource(Shortened.class)
  void aRecordWithoutARow_isCreatedWithoutAnOptionalText_andIsReported_whenTheTextIsTooLong(
      @NotNull Shortened record) {
    ObjectNode root = P4kTestCatalogues.tree();
    record.change.accept(root);

    assertReported(root, record.guid, record.column);

    assertThat(rows(record.table, record.guid)).isEqualTo(1);
    assertThat(value(record.table, record.column, record.guid)).isNull();
  }

  @Test
  void aBlueprintKeepsItsRecipe_andReportsIt_whenATextOfItIsTooLong() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    String groups =
        "SELECT count(*) FROM blueprint_requirement_group g JOIN blueprint b"
            + " ON b.id = g.blueprint_id WHERE b.p4k_uuid = ?";
    entityManager.flush();
    final Long before = jdbc.queryForObject(groups, Long.class, ARMS);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode name =
        (ObjectNode)
            P4kReducedRecords.value(
                P4kReducedRecords.meaning(
                        P4kReducedRecords.cost(
                            P4kReducedRecords.blueprintTiers(root, ARMS).getFirst(), 0))
                    .get("debugName"));
    name.put("sourceText", LONG);

    assertReported(root, ARMS, "requirement_groups");

    assertThat(before).isPositive();
    assertThat(jdbc.queryForObject(groups, Long.class, ARMS)).isEqualTo(before);
  }

  @Test
  void aContractStoresATitleLongerThanABoundedColumn() {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode row = P4kReducedRecords.row(root, CONTRACTS, GUID, BATTAGLIA.toString());
    row.put("title", P4kReducedRecords.text(root, "@krt_title", LONG, LONG));

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();

    assertThat(value("game_contract", "title", BATTAGLIA)).isEqualTo(LONG);
    assertThat(unreadable(P4kImportRuns.report(changeRepository, runId), BATTAGLIA))
        .doesNotContain("title");
  }

  @Test
  void aTextWithTheCharacterZero_endsNoRun_andIsReported() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    final String before = value("game_contract", "title", BATTAGLIA);
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode row = P4kReducedRecords.row(root, CONTRACTS, GUID, BATTAGLIA.toString());
    row.put("title", P4kReducedRecords.text(root, "@krt_title", "a\0b", "a\0b"));

    assertReported(root, BATTAGLIA, "title");

    assertThat(value("game_contract", "title", BATTAGLIA)).isNotNull().isEqualTo(before);
  }

  @Test
  void aMatchedItemKeepsItsP4kType_andReportsIt_whenTheNewOneIsTooLong() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    final String before = value("game_item", "p4k_type", P4kTestCatalogues.SHIELD);
    ObjectNode root = P4kTestCatalogues.tree();
    P4kReducedRecords.attachment(root, P4kTestCatalogues.SHIELD).put("itemType", "t".repeat(200));

    assertReported(root, P4kTestCatalogues.SHIELD, "wiki_type");

    assertThat(value("game_item", "p4k_type", P4kTestCatalogues.SHIELD))
        .isNotNull()
        .isEqualTo(before);
  }

  @ParameterizedTest
  @CsvSource({"slug, slug, store_name", "storeName, store_name, slug"})
  void aShipKeepsItsRsiText_andReportsIt_whenTheNewOneIsTooLong(
      @NotNull String field, @NotNull String column, @NotNull String other) {
    ObjectNode root = P4kTestCatalogues.tree();
    ObjectNode binding = binding(root);
    runs.apply(P4kTestCatalogues.bytes(root), true);
    assertThat(rsi(column)).containsExactly("krt-" + field);
    binding.put(field, LONG);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();

    assertThat(rsi(column)).containsExactly("krt-" + field);
    assertThat(rsi(other)).doesNotContainNull().hasSize(1);
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> UNREADABLE.equals(change.getNewValue()))
        .extracting(P4kImportChange::getFieldName)
        .contains(field);
  }

  @ParameterizedTest
  @CsvSource({"0", "-7"})
  void anRsiIdThatIsNotPositive_bindsNoShip_andIsReported(int rsiId) {
    ObjectNode root = P4kTestCatalogues.tree();
    binding(root).put("rsiId", rsiId);

    UUID runId = runs.apply(P4kTestCatalogues.bytes(root), true).runId();

    assertThat(rsi("slug")).isEmpty();
    assertThat(P4kImportRuns.report(changeRepository, runId))
        .filteredOn(change -> UNREADABLE.equals(change.getNewValue()))
        .filteredOn(change -> P4kReducedRecords.STORE_SLUGS.equals(change.getClassName()))
        .extracting(P4kImportChange::getFieldName)
        .containsExactly("rsiId");
  }

  @Test
  void aLoadoutPortWithoutItsFlags_keepsTheTree_andIsReportedOnce() {
    runs.apply(P4kTestCatalogues.fixtureBytes(), true);
    ObjectNode root = P4kTestCatalogues.tree();
    ArrayNode ports =
        P4kReducedRecords.ports(P4kReducedRecords.loadout(root, P4kTestCatalogues.PLAYER_SHIP));
    ports.forEach(port -> ((ObjectNode) port).remove("flags"));

    assertReported(root, P4kTestCatalogues.PLAYER_SHIP, "ports.flags");
  }

  /**
   * Binds the player ship to a store entry.
   *
   * @param root the catalogue tree
   * @return the row
   */
  @NotNull
  private static ObjectNode binding(@NotNull ObjectNode root) {
    return P4kReducedRecords.rows(root, P4kReducedRecords.STORE_SLUGS)
        .addObject()
        .put("rsiId", 999_999)
        .put("slug", "krt-slug")
        .put("storeName", "krt-storeName")
        .put(CLASS_NAME, "KRT_Class")
        .put("shipGuid", P4kTestCatalogues.PLAYER_SHIP.toString())
        .put("retired", false);
  }

  @NotNull
  private List<String> rsi(@NotNull String column) {
    entityManager.flush();
    return jdbc.queryForList(
        "SELECT i.%s FROM ship_type_rsi_identity i JOIN ship_type s ON s.id = i.ship_type_id"
                .formatted(column)
            + " WHERE s.p4k_uuid = ?",
        String.class,
        P4kTestCatalogues.PLAYER_SHIP);
  }

  /**
   * Previews and applies a catalogue and checks that both report a column of a record once.
   *
   * @param root the catalogue tree
   * @param guid the record's GUID
   * @param column the column
   */
  private void assertReported(
      @NotNull ObjectNode root, @NotNull UUID guid, @NotNull String column) {
    byte[] catalogue = P4kTestCatalogues.bytes(root);
    assertThat(unreadable(runs.previewWithReport(catalogue).changes(), guid))
        .containsOnlyOnce(column);

    UUID runId = runs.apply(catalogue, true).runId();

    assertThat(unreadable(P4kImportRuns.report(changeRepository, runId), guid))
        .containsOnlyOnce(column);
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

  private long rows(@NotNull String table, @NotNull UUID guid) {
    entityManager.flush();
    return jdbc.queryForObject(
        "SELECT count(*) FROM %s WHERE p4k_uuid = ?".formatted(table), Long.class, guid);
  }

  private String value(@NotNull String table, @NotNull String column, @NotNull UUID guid) {
    entityManager.flush();
    return jdbc.queryForObject(
        "SELECT %s::text FROM %s WHERE p4k_uuid = ?".formatted(column, table), String.class, guid);
  }
}
