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
import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellSpecimen.Fault;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKindCompleteness;
import jakarta.persistence.EntityManager;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.node.ObjectNode;

/**
 * Whatever cell of a corrected item's rows the export cannot read, an APPLY loses and moves nothing
 * (REQ-P4K-092): each stored value stays, or is the one a correction gives it, and a correction
 * whose value is not stored has opened its case. One export holds a corrected copy of {@link
 * P4kCellSpecimen} for each of up to {@link #CELLS} cells of the datasets a correction reaches; of
 * the cells the reader makes the same item of, one. A cell that joins a row to its record leaves a
 * part of the catalogue incomplete, of which a run removes nothing, so these cells have an export
 * of their own. Items without a correction are the matter of {@link P4kGeneratedFaultImportTest}.
 */
@SpringBootTest
@Transactional
class P4kUnreadableCellImportTest {

  /** The tables the specimen's rows feed, each with the columns that order an item's rows. */
  private static final Map<String, String> TABLES =
      Map.ofEntries(
          Map.entry("game_item_weapon_mode", "position"),
          Map.entry("game_item_port", "container, ordinal"),
          Map.entry("game_item_default_mount", "vehicle_guid"),
          Map.entry("game_item_stat", "property"),
          Map.entry("game_item_fact", "fact"),
          Map.entry("game_item_tags", "game_item_id"),
          Map.entry("game_item_cargo_grid", "game_item_id"),
          Map.entry("game_item_flight_controller", "game_item_id"),
          Map.entry("game_item_fuel_capacity", "game_item_id"),
          Map.entry("game_item_mining_laser", "game_item_id"),
          Map.entry("game_item_missile", "game_item_id"),
          Map.entry("game_item_pilot_control", "game_item_id"),
          Map.entry("game_item_resource_output", "game_item_id"),
          Map.entry("game_item_signature", "game_item_id"),
          Map.entry("game_item_unstated_draw", "game_item_id"));

  /** The columns that hold no value of the catalogue, or tell only whether it is attested. */
  private static final Set<String> IGNORED =
      Set.of("id", "game_item_id", "version", "created_at", "updated_at", "p4k_value_origin");

  /** The column of a snapshot's query naming the item. */
  private static final String ITEM = "item_guid";

  /** The corrections of a corrected copy, the last one of the second vehicle of its mounts. */
  private static final List<Correction> CORRECTIONS =
      List.of(
          new Correction("stats.weapon.fireModes[0].fireRate", null, "1234.0"),
          new Correction("stats.weapon.fireModes[2].fireRate", null, "4321.0"),
          new Correction("stats.weapon.fireModes[4].pellets", null, "77"),
          new Correction("stats.weapon.ammo.damage.energy", null, "99.0"),
          new Correction("stats.weapon.fireActions[0].fireRate", null, "555.0"),
          new Correction("stats.health", null, "777.0"),
          new Correction("ports.ports[0].maxSize", null, "7"),
          new Correction("ports.ports[1].minSize", null, "1"),
          new Correction(
              "defaultMounts.vehicles",
              1,
              "{\"vehicleGuid\":\"db599a7a-7d25-4045-b770-c0c0ab3538e6\",\"editable\":9,\"fixed\":3}"));

  /** How many cells an export breaks; an import takes much longer the more it cannot correct. */
  private static final int CELLS = 50;

  /** How many differences a failure shows. */
  private static final int SHOWN = 60;

  @Autowired private P4kImportService service;
  @Autowired private P4kImportJobRepository jobRepository;
  @Autowired private P4kCorrectionRepository correctionRepository;
  @Autowired private P4kReviewCaseRepository caseRepository;
  @Autowired private P4kImportChangeRepository changeRepository;
  @Autowired private GameItemRepository gameItemRepository;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbc;

  /**
   * A correction of a copy.
   *
   * @param path the field path
   * @param index the list index, or {@code null}
   * @param value the corrected value as JSON
   */
  private record Correction(@NotNull String path, @Nullable Integer index, @NotNull String value) {}

  /**
   * A copy of the specimen.
   *
   * @param guid the copy's GUID
   * @param recordIndex the copy's record index
   * @param unread the cell its export cannot read, or none
   * @param corrections the corrections of the copy
   */
  private record Copy(
      @NotNull UUID guid,
      long recordIndex,
      @NotNull List<Cell> unread,
      @NotNull List<Correction> corrections) {}

  /**
   * What the reader makes of a copy.
   *
   * @param item the item, empty when it does not know it
   * @param completeness which parts of the catalogue list every record
   */
  private record Reading(
      @NotNull Optional<P4kItemDto> item, @NotNull Map<String, P4kKindCompleteness> completeness) {}

  /**
   * A stored value of an item.
   *
   * @param table the table
   * @param row the row's place among the item's rows of the table
   * @param column the column
   */
  private record Place(@NotNull String table, int row, @NotNull String column) {}

  /**
   * Applies the readable export, the one with a cell broken in each copy twice, and the readable
   * one with the corrections again; the last tells what each correction may change.
   *
   * @param joining whether the cells are those that join a row to its record
   * @param cells the cells
   */
  @ParameterizedTest(name = "{index} joining = {0}")
  @MethodSource("cells")
  void anUnreadableCellOfACorrectedItem_losesAndMovesNoStoredValue(
      boolean joining, @NotNull List<Cell> cells) {
    P4kCellSpecimen specimen = new P4kCellSpecimen();
    final List<Copy> copies = copies(cells);
    final byte[] readable = export(specimen, copies, false);
    final byte[] broken = export(specimen, copies, true);
    assertThat(completeness(broken).equals(completeness(readable))).isNotEqualTo(joining);
    P4kImportRuns runs = new P4kImportRuns(service, jobRepository);
    runs.apply(readable, false, true);
    final Map<UUID, Map<Place, String>> before = snapshot();
    final Map<UUID, Map<UUID, Correction>> made = new HashMap<>();
    copies.forEach(copy -> made.put(copy.guid(), correct(copy)));

    List<String> previewed = reported(runs.previewWithReport(broken).changes());
    List<String> applied = reported(apply(runs, broken));
    final Map<UUID, Map<Place, String>> after = snapshot();
    final Set<UUID> missed = missedCorrections();
    List<String> repeated = reported(apply(runs, broken));
    final Map<UUID, Map<Place, String>> again = snapshot();
    final Set<UUID> missedAgain = missedCorrections();
    runs.apply(readable, false, true);
    final Map<UUID, Map<Place, String>> corrected = snapshot();

    Map<Correction, Set<Place>> reach = new HashMap<>();
    copies.stream()
        .filter(copy -> copy.unread().isEmpty())
        .forEach(copy ->
            reach.put(
                copy.corrections().getFirst(),
                changed(before.get(copy.guid()), corrected.get(copy.guid()))));
    assertThat(reach.values()).hasSameSizeAs(CORRECTIONS).noneMatch(Set::isEmpty);
    List<String> differences = new ArrayList<>();
    for (Copy copy : copies) {
      assertThat(before.get(copy.guid()).keySet().stream().map(Place::table).distinct())
          .hasSameSizeAs(TABLES.keySet());
      Map<Correction, Boolean> stored = new HashMap<>();
      made.get(copy.guid())
          .forEach((id, correction) -> stored.put(correction, !missed.contains(id)));
      differences(
              before.get(copy.guid()),
              after.getOrDefault(copy.guid(), Map.of()),
              corrected.get(copy.guid()),
              place ->
                  stored.entrySet().stream()
                      .filter(entry -> reach.get(entry.getKey()).contains(place))
                      .map(Map.Entry::getValue)
                      .collect(Collectors.toSet()))
          .map(difference -> copy.unread() + ": " + difference)
          .forEach(differences::add);
    }
    assertThat(differences.stream().limit(SHOWN))
        .as("%d differences in %d copies", differences.size(), copies.size())
        .isEmpty();
    assertThat(applied).as("the APPLY reports what the preview did").isEqualTo(previewed);
    assertThat(again).as("a second APPLY changes nothing").isEqualTo(after);
    assertThat(missedAgain).isEqualTo(missed);
    assertThat(repeated)
        .filteredOn(line -> line.startsWith("CORRECTED"))
        .isEqualTo(applied.stream().filter(line -> line.startsWith("CORRECTED")).toList());
  }

  /**
   * Shares the cells out among exports.
   *
   * @return per export whether its cells join a row to its record, and the cells
   */
  @NotNull
  static Stream<Arguments> cells() {
    P4kCellSpecimen specimen = new P4kCellSpecimen();
    return Stream.of(false, true)
        .flatMap(joining -> {
          List<Cell> cells = readDifferently(specimen, joining);
          return IntStream.iterate(0, from -> from < cells.size(), from -> from + CELLS)
              .mapToObj(from -> cells.subList(from, Math.min(from + CELLS, cells.size())))
              .map(part -> Arguments.of(joining, part));
        });
  }

  @NotNull
  private List<P4kImportChange> apply(@NotNull P4kImportRuns runs, byte @NotNull [] export) {
    return P4kImportRuns.report(
        changeRepository, Objects.requireNonNull(runs.apply(export, false, true).runId()));
  }

  /**
   * Describes the report rows of the copies; the fixture's items are listed by a preview only.
   *
   * @param changes the report rows
   * @return one line per row
   */
  @NotNull
  private static List<String> reported(@NotNull List<P4kImportChange> changes) {
    return P4kImportRuns.lines(changes, P4kKind.ITEM).stream()
        .filter(line -> line.contains(P4kCellSpecimen.CLASS_NAME))
        .toList();
  }

  /**
   * Lists the corrections the last run did not store.
   *
   * @return the ids of the corrections with an open case of the reason
   */
  @NotNull
  private Set<UUID> missedCorrections() {
    entityManager.flush();
    entityManager.clear();
    return caseRepository.findByReasonIn(Set.of(P4kReviewReason.CORRECTION_TARGET_MISSING)).stream()
        .map(P4kReviewCase::getCorrectionId)
        .collect(Collectors.toSet());
  }

  @NotNull
  private Map<UUID, Correction> correct(@NotNull Copy copy) {
    Map<UUID, Correction> made = new HashMap<>();
    for (Correction correction : copy.corrections()) {
      made.put(
          correctionRepository
              .save(
                  P4kTestCorrections.curators(
                      P4kKind.ITEM,
                      copy.guid(),
                      correction.path(),
                      correction.index(),
                      correction.value()))
              .getId(),
          correction);
    }
    return made;
  }

  @NotNull
  private static Set<Place> changed(
      @NotNull Map<Place, String> before, @NotNull Map<Place, String> after) {
    return before.entrySet().stream()
        .filter(stored -> !stored.getValue().equals(after.get(stored.getKey())))
        .map(Map.Entry::getKey)
        .collect(Collectors.toSet());
  }

  /**
   * Lists the values of an item that are not the ones the run had to store: the corrected one where
   * every correction reaching the value is stored, the earlier one where none is, and either where
   * only some are.
   *
   * @param before the values before the run
   * @param after the values after it
   * @param corrected the values with every correction applied
   * @param stored whether the corrections reaching a value are stored
   * @return one line per difference
   */
  @NotNull
  private static Stream<String> differences(
      @NotNull Map<Place, String> before,
      @NotNull Map<Place, String> after,
      @NotNull Map<Place, String> corrected,
      @NotNull Function<Place, Set<Boolean>> stored) {
    return Stream.concat(before.keySet().stream(), after.keySet().stream())
        .distinct()
        .filter(place -> {
          String now = after.get(place);
          Set<Boolean> reaching = stored.apply(place);
          boolean kept = Objects.equals(before.get(place), now);
          boolean replaced = Objects.equals(corrected.get(place), now);
          return reaching.size() > 1
              ? !kept && !replaced
              : reaching.contains(true) ? !replaced : !kept;
        })
        .map(place ->
            place
                + " "
                + before.get(place)
                + " -> "
                + after.get(place)
                + " instead of "
                + corrected.get(place));
  }

  /**
   * Lists the cells near the corrections, one for each item the reader makes of them.
   *
   * @param specimen the specimen
   * @param joining whether to list the cells that leave a part of the catalogue incomplete
   * @return the cells
   */
  @NotNull
  private static List<Cell> readDifferently(@NotNull P4kCellSpecimen specimen, boolean joining) {
    UUID guid = UUID.randomUUID();
    Reading readable = read(specimen, guid, List.of());
    Map<Optional<P4kItemDto>, Cell> cells = new LinkedHashMap<>();
    for (Cell cell : specimen.cells(Fault.UNREADABLE)) {
      if (cell.isNearCorrections()) {
        Reading unread = read(specimen, guid, List.of(cell));
        if (unread.completeness().equals(readable.completeness()) != joining) {
          cells.putIfAbsent(unread.item(), cell);
        }
      }
    }
    cells.remove(readable.item());
    return List.copyOf(cells.values());
  }

  /** What the reader makes of a copy with some unreadable cells. */
  @NotNull
  private static Reading read(
      @NotNull P4kCellSpecimen specimen, @NotNull UUID guid, @NotNull List<Cell> unread) {
    ObjectNode root = P4kTestCatalogues.tree();
    specimen.addTo(root, guid, P4kCellSpecimen.FIRST_RECORD, unread);
    P4kCatalogue catalogue = read(P4kTestCatalogues.bytes(root));
    return new Reading(
        catalogue.items().stream().filter(item -> guid.toString().equals(item.guid())).findFirst(),
        catalogue.head().completeness());
  }

  @NotNull
  private static P4kCatalogue read(byte @NotNull [] export) {
    return P4kTestCatalogues.reader().read(new ByteArrayInputStream(export), Long.MAX_VALUE);
  }

  @NotNull
  private static Map<String, P4kKindCompleteness> completeness(byte @NotNull [] export) {
    return read(export).head().completeness();
  }

  /**
   * Makes the copies and saves their items: one per cell with every correction, and a readable one
   * per correction.
   *
   * @param cells the cells
   * @return the copies
   */
  @NotNull
  private List<Copy> copies(@NotNull List<Cell> cells) {
    List<Copy> copies = new ArrayList<>();
    for (Cell cell : cells) {
      copies.add(copy(copies.size(), List.of(cell), CORRECTIONS));
    }
    for (Correction correction : CORRECTIONS) {
      copies.add(copy(copies.size(), List.of(), List.of(correction)));
    }
    gameItemRepository.saveAll(copies.stream().map(P4kUnreadableCellImportTest::item).toList());
    return copies;
  }

  @NotNull
  private static Copy copy(
      int place, @NotNull List<Cell> unread, @NotNull List<Correction> corrections) {
    return new Copy(
        UUID.randomUUID(),
        P4kCellSpecimen.FIRST_RECORD + (long) place * P4kCellSpecimen.RECORDS,
        unread,
        corrections);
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
        specimen.addTo(
            root, copy.guid(), copy.recordIndex(), unreadable ? copy.unread() : List.of()));
    return P4kTestCatalogues.bytes(root);
  }

  /**
   * Reads the rows of every item in every table.
   *
   * @return the values as text, by item GUID and place
   */
  @NotNull
  private Map<UUID, Map<Place, String>> snapshot() {
    entityManager.flush();
    entityManager.clear();
    Map<UUID, Map<Place, String>> items = new HashMap<>();
    TABLES.forEach((table, order) -> {
      Map<UUID, Integer> rows = new HashMap<>();
      String query =
          "SELECT i.p4k_uuid AS "
              + ITEM
              + ", t.* FROM "
              + table
              + " t JOIN game_item i ON i.id = t.game_item_id WHERE i.p4k_uuid IS NOT NULL"
              + " ORDER BY i.p4k_uuid, "
              + order.replace("game_item_id", "t.game_item_id");
      for (Map<String, Object> row : jdbc.queryForList(query)) {
        UUID item = (UUID) row.get(ITEM);
        int place = rows.merge(item, 1, Integer::sum) - 1;
        Map<Place, String> values = items.computeIfAbsent(item, _ -> new HashMap<>());
        row.forEach((column, value) -> {
          if (!IGNORED.contains(column) && !ITEM.equals(column)) {
            values.put(new Place(table, place, column), String.valueOf(value));
          }
        });
      }
    });
    return items;
  }
}
