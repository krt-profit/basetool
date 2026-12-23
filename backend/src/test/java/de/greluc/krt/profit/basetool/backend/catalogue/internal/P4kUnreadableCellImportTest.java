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
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kImportJobRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellSpecimen.Cell;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * Whatever cell of an item's rows the export cannot read, an APPLY loses and moves nothing
 * (REQ-P4K-003, REQ-P4K-092): each stored value stays, or is the one a correction gives it. One
 * export holds a copy of {@link P4kCellSpecimen} per cell, each with that one cell unreadable, once
 * without and once with corrections.
 */
@SpringBootTest
@Transactional
class P4kUnreadableCellImportTest {

  /** The tables the specimen's rows feed, each with the columns that order an item's rows. */
  private static final Map<String, String> TABLES =
      Map.of(
          "game_item_weapon_mode", "position",
          "game_item_port", "container, ordinal",
          "game_item_default_mount", "vehicle_guid",
          "game_item_stat", "property",
          "game_item_fact", "fact",
          "game_item_signature", "game_item_id",
          "game_item_resource_output", "game_item_id");

  /** The columns that hold no value of the catalogue, or tell only whether it is attested. */
  private static final Set<String> IGNORED =
      Set.of("id", "game_item_id", "version", "created_at", "updated_at", "p4k_value_origin");

  /** The column of a snapshot's query naming the item. */
  private static final String ITEM = "item_guid";

  /** The corrections of a corrected copy besides its mounts: paths and JSON values. */
  private static final Map<String, String> CORRECTIONS =
      Map.ofEntries(
          Map.entry("stats.weapon.fireModes[0].fireRate", "1234.0"),
          Map.entry("stats.weapon.fireModes[2].fireRate", "4321.0"),
          Map.entry("stats.weapon.fireModes[4].pellets", "77"),
          Map.entry("stats.weapon.ammo.damage.energy", "99.0"),
          Map.entry("stats.weapon.fireActions[0].fireRate", "555.0"),
          Map.entry("stats.health", "777.0"),
          Map.entry("ports.ports[0].maxSize", "7"),
          Map.entry("ports.ports[1].minSize", "1"));

  /** The mounts a corrected copy states for the second vehicle of its list. */
  private static final String CORRECTED_MOUNTS =
      "{\"vehicleGuid\":\"db599a7a-7d25-4045-b770-c0c0ab3538e6\",\"editable\":9,\"fixed\":3}";

  /** How many differences a failure shows. */
  private static final int SHOWN = 60;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  /**
   * A copy of the specimen.
   *
   * @param guid the copy's GUID
   * @param recordIndex the copy's record index
   * @param unread the cell its export cannot read
   * @param corrected whether {@link #CORRECTIONS} and {@link #CORRECTED_MOUNTS} apply to it
   */
  private record Copy(
      @NotNull UUID guid, long recordIndex, @NotNull Cell unread, boolean corrected) {}

  @Test
  void anUnreadableCellOfAnItem_losesAndMovesNoStoredValue() {
    assertNothingLostOrMoved(cell -> !cell.joinsRows());
  }

  @Test
  void anUnreadableKeyThatJoinsTheRowsOfAnItem_losesAndMovesNoStoredValue() {
    assertNothingLostOrMoved(Cell::joinsRows);
  }

  /**
   * Applies the readable export, the one with a cell unreadable in each copy, and the readable one
   * with the corrections again; the last tells what each correction may change.
   *
   * @param chosen the cells to make unreadable
   */
  private void assertNothingLostOrMoved(@NotNull Predicate<Cell> chosen) {
    P4kCellSpecimen specimen = new P4kCellSpecimen();
    List<Copy> copies = copies(specimen, chosen);
    P4kImportRuns runs = new P4kImportRuns(service, jobRepository);
    byte[] readable = export(specimen, copies, false);
    runs.apply(readable, false, true);
    final Map<UUID, Map<String, List<Map<String, String>>>> before = snapshot();
    copies.stream().filter(Copy::corrected).forEach(copy -> correct(copy.guid()));

    runs.apply(export(specimen, copies, true), false, true);
    final Map<UUID, Map<String, List<Map<String, String>>>> after = snapshot();
    runs.apply(readable, false, true);
    final Map<UUID, Map<String, List<Map<String, String>>>> corrected = snapshot();

    List<String> differences = new ArrayList<>();
    for (Copy copy : copies) {
      assertThat(before.get(copy.guid())).hasSameSizeAs(TABLES.keySet());
      for (String table : TABLES.keySet()) {
        differences(
                before.get(copy.guid()).get(table),
                after.getOrDefault(copy.guid(), Map.of()).getOrDefault(table, List.of()),
                corrected.get(copy.guid()).get(table))
            .map(difference ->
                copy.unread()
                    + (copy.corrected() ? " corrected: " : ": ")
                    + table
                    + ' '
                    + difference)
            .forEach(differences::add);
      }
    }
    assertThat(differences.stream().limit(SHOWN))
        .as("%d differences in %d copies", differences.size(), copies.size())
        .isEmpty();
  }

  private void correct(@NotNull UUID item) {
    CORRECTIONS.forEach((path, value) ->
        correctionRepository.save(
            P4kTestCorrections.curators(P4kKind.ITEM, item, path, null, value)));
    correctionRepository.save(
        P4kTestCorrections.curators(
            P4kKind.ITEM, item, "defaultMounts.vehicles", 1, CORRECTED_MOUNTS));
  }

  /**
   * Lists the values of an item's rows in one table that are neither the stored nor the corrected
   * ones.
   *
   * @param before the rows before the run
   * @param after the rows after it
   * @param corrected the rows with every correction applied
   * @return one line per difference
   */
  @NotNull
  private static Stream<String> differences(
      @NotNull List<Map<String, String>> before,
      @NotNull List<Map<String, String>> after,
      @NotNull List<Map<String, String>> corrected) {
    if (after.size() != before.size()) {
      return Stream.of(before.size() + " rows -> " + after.size());
    }
    List<String> lines = new ArrayList<>();
    for (int row = 0; row < before.size(); row++) {
      for (Map.Entry<String, String> stored : before.get(row).entrySet()) {
        String column = stored.getKey();
        String now = after.get(row).get(column);
        if (!stored.getValue().equals(now) && !corrected.get(row).get(column).equals(now)) {
          lines.add("[" + row + "]." + column + " " + stored.getValue() + " -> " + now);
        }
      }
    }
    return lines.stream();
  }

  /**
   * Makes two copies of the specimen per cell, one of them corrected, and saves their items.
   *
   * @param specimen the specimen
   * @param chosen the cells
   * @return the copies
   */
  @NotNull
  private List<Copy> copies(@NotNull P4kCellSpecimen specimen, @NotNull Predicate<Cell> chosen) {
    List<Copy> copies = new ArrayList<>();
    for (Cell cell : specimen.cells().stream().filter(chosen).toList()) {
      for (boolean corrected : new boolean[] {false, true}) {
        copies.add(
            new Copy(
                UUID.randomUUID(),
                P4kCellSpecimen.FIRST_RECORD + (long) copies.size() * P4kCellSpecimen.RECORDS,
                cell,
                corrected));
      }
    }
    gameItemRepository.saveAll(copies.stream().map(P4kUnreadableCellImportTest::item).toList());
    return copies;
  }

  @NotNull
  private static GameItem item(@NotNull Copy copy) {
    GameItem item = new GameItem();
    item.setName("Specimen " + copy.recordIndex());
    item.setP4kUuid(copy.guid());
    item.setSourceSystems(GameItemSourceSystem.BOTH);
    return item;
  }

  private static byte @NotNull [] export(
      @NotNull P4kCellSpecimen specimen, @NotNull List<Copy> copies, boolean unreadable) {
    ObjectNode root = P4kTestCatalogues.tree();
    copies.forEach(copy ->
        specimen.addTo(root, copy.guid(), copy.recordIndex(), unreadable ? copy.unread() : null));
    return P4kTestCatalogues.bytes(root);
  }

  /**
   * Reads the rows of every item in every table.
   *
   * @return the rows' columns as text, by item GUID and table, in their order
   */
  @NotNull
  private Map<UUID, Map<String, List<Map<String, String>>>> snapshot() {
    entityManager.flush();
    entityManager.clear();
    Map<UUID, Map<String, List<Map<String, String>>>> items = new HashMap<>();
    TABLES.forEach((table, order) -> {
      String query =
          "SELECT i.p4k_uuid AS "
              + ITEM
              + ", t.* FROM "
              + table
              + " t JOIN game_item i ON i.id = t.game_item_id WHERE i.p4k_uuid IS NOT NULL"
              + " ORDER BY i.p4k_uuid, "
              + order.replace("game_item_id", "t.game_item_id");
      for (Map<String, Object> row : jdbc.queryForList(query)) {
        Map<String, String> values = new TreeMap<>();
        row.forEach((column, value) -> {
          if (!IGNORED.contains(column) && !ITEM.equals(column)) {
            values.put(column, String.valueOf(value));
          }
        });
        items
            .computeIfAbsent((UUID) row.get(ITEM), _ -> new HashMap<>())
            .computeIfAbsent(table, _ -> new ArrayList<>())
            .add(values);
      }
    });
    return items;
  }
}
