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

package de.greluc.krt.profit.basetool.backend.catalogue.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves that the alias-resolving catalogue lookups read the entity table through its primary key
 * instead of scanning it, and still resolve a retired id to its surviving row.
 */
@SpringBootTest
@Transactional
class IdentityReferencesPrimaryKeyLookupTest {

  /** Rows each fixture adds beyond its own, so a full read exceeds every bound below. */
  private static final int FILLER_ROWS = 20;

  /** Each requested id costs at most one entry from the id branch and one from the outer read. */
  private static final int ROWS_READ_PER_ID = 2;

  private static final String PRIMARY_KEY_SCANS =
      "SELECT pg_stat_get_xact_numscans(c.conindid) FROM pg_constraint c"
          + " WHERE c.conrelid = CAST(? AS regclass) AND c.contype = 'p'";

  /** Heap rows read by sequential scans plus the entries read from every index of the table. */
  private static final String ROWS_READ =
      "SELECT pg_stat_get_xact_tuples_returned(t.oid)"
          + " + COALESCE(sum(pg_stat_get_xact_tuples_returned(i.indexrelid)), 0)"
          + " FROM pg_class t LEFT JOIN pg_index i ON i.indrelid = t.oid"
          + " WHERE t.oid = CAST(? AS regclass) GROUP BY t.oid";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private GameItemRepository items;
  @Autowired private MaterialRepository materials;
  @Autowired private ShipTypeRepository shipTypes;

  /** Takes the sequential scan away, as the planner does on a table of production size. */
  @BeforeEach
  void disableSequentialScans() {
    jdbc.execute("SET LOCAL enable_seqscan = off");
  }

  @Test
  void gameItemBatchLookupReadsThroughThePrimaryKey() {
    filler(this::gameItem);
    UUID live = gameItem();
    UUID survivor = gameItem();
    UUID retired = UUID.randomUUID();
    redirect("game_item_redirect", retired, survivor);
    List<UUID> ids = List.of(live, retired, survivor, UUID.randomUUID());

    List<GameItem> found =
        throughPrimaryKeys("game_item", "game_item_redirect", ids, () -> items.findAllById(ids));

    assertThat(found).extracting(GameItem::getId).containsExactlyInAnyOrder(live, survivor);
  }

  @Test
  void materialBatchLookupReadsThroughThePrimaryKey() {
    filler(this::material);
    UUID live = material();
    UUID survivor = material();
    UUID retired = UUID.randomUUID();
    redirect("material_redirect", retired, survivor);
    List<UUID> ids = List.of(live, retired, survivor, UUID.randomUUID());

    List<Material> found =
        throughPrimaryKeys("material", "material_redirect", ids, () -> materials.findAllById(ids));

    assertThat(found).extracting(Material::getId).containsExactlyInAnyOrder(live, survivor);
  }

  @Test
  void shipTypeBatchLookupReadsThroughThePrimaryKey() {
    filler(this::shipType);
    UUID live = shipType();
    UUID survivor = shipType();
    UUID retired = UUID.randomUUID();
    redirect("ship_type_redirect", retired, survivor);
    List<UUID> ids = List.of(live, retired, survivor, UUID.randomUUID());

    List<ShipType> found =
        throughPrimaryKeys(
            "ship_type", "ship_type_redirect", ids, () -> shipTypes.findAllById(ids));

    assertThat(found).extracting(ShipType::getId).containsExactlyInAnyOrder(live, survivor);
  }

  @Test
  void gameItemSingleLookupResolvesARetiredIdThroughThePrimaryKey() {
    filler(this::gameItem);
    UUID survivor = gameItem();
    UUID retired = UUID.randomUUID();
    redirect("game_item_redirect", retired, survivor);

    assertThat(
            throughPrimaryKeys(
                "game_item", "game_item_redirect", List.of(retired), () -> items.findById(retired)))
        .get()
        .extracting(GameItem::getId)
        .isEqualTo(survivor);
  }

  @Test
  void shipTypeSingleLookupResolvesARetiredIdThroughThePrimaryKey() {
    filler(this::shipType);
    UUID survivor = shipType();
    UUID retired = UUID.randomUUID();
    redirect("ship_type_redirect", retired, survivor);

    assertThat(
            throughPrimaryKeys(
                "ship_type",
                "ship_type_redirect",
                List.of(retired),
                () -> shipTypes.findById(retired)))
        .get()
        .extracting(ShipType::getId)
        .isEqualTo(survivor);
  }

  @Test
  void anEmptyBatchReadsNothing() {
    assertThat(items.findAllById(List.of())).isEmpty();
    assertThat(materials.findAllById(List.of())).isEmpty();
    assertThat(shipTypes.findAllById(List.of())).isEmpty();
  }

  /**
   * Runs a lookup and asserts, before handing back its result, that it used both primary keys and
   * read no more rows of either table than the requested ids account for. The per-transaction
   * counters stay pending in this backend until commit, so each delta counts this lookup alone.
   */
  private <T> T throughPrimaryKeys(
      String table, String redirectTable, List<UUID> ids, Supplier<T> lookup) {
    long tableKeyScans = counter(PRIMARY_KEY_SCANS, table);
    long redirectKeyScans = counter(PRIMARY_KEY_SCANS, redirectTable);
    long tableRows = counter(ROWS_READ, table);
    long redirectRows = counter(ROWS_READ, redirectTable);

    T result = lookup.get();

    long bound = (long) ROWS_READ_PER_ID * ids.size();
    assertThat(counter(ROWS_READ, table) - tableRows)
        .as("%s rows read", table)
        .isLessThanOrEqualTo(bound);
    assertThat(counter(ROWS_READ, redirectTable) - redirectRows)
        .as("%s rows read", redirectTable)
        .isLessThanOrEqualTo(bound);
    assertThat(counter(PRIMARY_KEY_SCANS, table))
        .as("%s primary key scans", table)
        .isGreaterThan(tableKeyScans);
    assertThat(counter(PRIMARY_KEY_SCANS, redirectTable))
        .as("%s primary key scans", redirectTable)
        .isGreaterThan(redirectKeyScans);
    return result;
  }

  private long counter(String query, String table) {
    Long value = jdbc.queryForObject(query, Long.class, table);
    assertThat(value).as("%s statistics counter", table).isNotNull();
    return value;
  }

  private static void filler(Supplier<UUID> row) {
    for (int index = 0; index < FILLER_ROWS; index++) {
      row.get();
    }
  }

  private UUID gameItem() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO game_item (id, name, kind, source_systems)"
            + " VALUES (?, ?, 'GENERIC', 'WIKI_ONLY')",
        id,
        "Key lookup item " + id);
    return id;
  }

  private UUID material() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO material (id, name, type, quantity_type, is_manual_raw_material,"
            + " is_job_order, is_visible, source_systems)"
            + " VALUES (?, ?, 'RAW', 'SCU', false, false, true, 'UEX_ONLY')",
        id,
        "Key lookup material " + id);
    return id;
  }

  private UUID shipType() {
    UUID id = UUID.randomUUID();
    jdbc.update("INSERT INTO ship_type (id, name) VALUES (?, ?)", id, "Key lookup ship " + id);
    return id;
  }

  private void redirect(String table, UUID retired, UUID survivor) {
    jdbc.update(
        "INSERT INTO " + table + " (id, canonical_id, retired_snapshot) VALUES (?, ?, '{}'::jsonb)",
        retired,
        survivor);
  }
}
