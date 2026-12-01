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

package de.greluc.krt.profit.basetool.backend.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import de.greluc.krt.profit.basetool.backend.support.RepositoryRoot;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Holds the module table of REQ-DATA-020 in {@code docs/specs/data-persistence.md} to the ownership
 * map {@link TableOwnershipTest} reads: every row lists exactly the tables the map assigns to its
 * module, and its count matches its list.
 */
class TableOwnershipSpecTableTest {

  /** The spec that renders the ownership map, relative to the repository root. */
  private static final String SPEC = "docs/specs/data-persistence.md";

  /** The heading that opens the requirement's section. */
  private static final String SECTION_HEADING = "### REQ-DATA-020 ";

  /** The header row of the module table inside the section. */
  private static final String TABLE_HEADER = "| Module | Tables | Tables owned |";

  /** One body row: the module in backticks, the count, then the backticked tables. */
  private static final Pattern ROW = Pattern.compile("^\\| `([a-z]+)` \\| (\\d+) \\| (.+) \\|$");

  /** One backticked table name inside a row's list. */
  private static final Pattern TABLE = Pattern.compile("`([a-z0-9_]+)`");

  /**
   * One row of the spec's module table.
   *
   * @param module the owning module
   * @param count the stated number of tables
   * @param tables the listed tables, in their written order
   */
  private record SpecRow(@NotNull String module, int count, @NotNull List<String> tables) {}

  @Test
  @DisplayName(
      "every row of the REQ-DATA-020 table lists exactly the tables the map gives its module")
  void specTableListsTheMapsTablesUnderTheirOwners() throws IOException {
    List<SpecRow> rows = rowsOf(specLines());

    assertThat(ownersIn(rows))
        .as(
            "table -> module of the REQ-DATA-020 table in %s against %s; add a table to both",
            SPEC, TableOwnershipTest.OWNERSHIP_RESOURCE)
        .containsExactlyInAnyOrderEntriesOf(TableOwnershipTest.ownership());
    assertThat(listedTwice(rows)).as("tables listed more than once in %s", SPEC).isEmpty();
  }

  @Test
  @DisplayName("every row's count of the REQ-DATA-020 table matches its list")
  void specTableCountsMatchTheirLists() throws IOException {
    assertThat(miscounted(rowsOf(specLines())))
        .as("rows of the REQ-DATA-020 table in %s whose count differs from their list", SPEC)
        .isEmpty();
  }

  @Test
  @DisplayName("proof: a row whose count differs from its list is reported")
  void aMiscountedRowIsReported() {
    List<SpecRow> rows = rowsOf(plantedSpec("| `audit` | 2 | `audit_event` |"));

    assertThat(miscounted(rows)).containsExactly("audit");
  }

  @Test
  @DisplayName("proof: a table listed under two modules is reported")
  void aTableListedTwiceIsReported() {
    List<SpecRow> rows =
        rowsOf(plantedSpec("| `audit` | 1 | `audit_event` |", "| `bank` | 1 | `audit_event` |"));

    assertThat(listedTwice(rows)).containsExactly("audit_event");
  }

  @Test
  @DisplayName("proof: a spec without the REQ-DATA-020 table fails instead of passing empty")
  void aSpecWithoutTheTableFails() {
    assertThatIllegalStateException()
        .isThrownBy(() -> rowsOf(List.of(SECTION_HEADING + "ownership", "", "No table.")));
  }

  @Test
  @DisplayName("proof: a row the parser cannot read fails instead of being skipped")
  void anUnreadableRowFails() {
    assertThatIllegalStateException()
        .isThrownBy(() -> rowsOf(plantedSpec("| identity | 8 | app_user |")));
  }

  @Test
  @DisplayName("proof: a count beyond an int fails as an unreadable row")
  void aCountBeyondAnIntFails() {
    assertThatIllegalStateException()
        .isThrownBy(() -> rowsOf(plantedSpec("| `audit` | 99999999999 | `audit_event` |")))
        .withMessageContaining("99999999999");
  }

  private static List<String> specLines() throws IOException {
    return Files.readAllLines(RepositoryRoot.find().resolve(SPEC), StandardCharsets.UTF_8);
  }

  private static List<String> plantedSpec(String... rows) {
    List<String> lines = new ArrayList<>();
    lines.add(SECTION_HEADING + "ownership");
    lines.add("");
    lines.add(TABLE_HEADER);
    lines.add("| --- | ---: | --- |");
    lines.addAll(List.of(rows));
    lines.add("");
    lines.add("### REQ-DATA-021 next");
    return lines;
  }

  /**
   * Reads the module table of the REQ-DATA-020 section.
   *
   * @param lines the spec's lines
   * @return the table's body rows, in written order
   * @throws IllegalStateException when the section or its table is missing, or a body row does not
   *     have the module, count and table-list shape
   */
  private static @NotNull List<SpecRow> rowsOf(@NotNull List<String> lines) {
    int section = indexOf(lines, 0, line -> line.startsWith(SECTION_HEADING));
    int header = indexOf(lines, section + 1, TABLE_HEADER::equals);
    if (lines.subList(section + 1, header).stream().anyMatch(line -> line.startsWith("#"))) {
      throw new IllegalStateException("REQ-DATA-020 has no module table in " + SPEC);
    }
    List<SpecRow> rows = new ArrayList<>();
    for (String line : lines.subList(header + 2, lines.size())) {
      if (!line.startsWith("|")) {
        break;
      }
      Matcher row = ROW.matcher(line);
      if (!row.matches()) {
        throw new IllegalStateException("unreadable row of the REQ-DATA-020 table: " + line);
      }
      List<String> tables = TABLE.matcher(row.group(3)).results().map(m -> m.group(1)).toList();
      rows.add(new SpecRow(row.group(1), countOf(row.group(2), line), tables));
    }
    return rows;
  }

  private static int countOf(String digits, String line) {
    try {
      return Integer.parseInt(digits);
    } catch (NumberFormatException e) {
      throw new IllegalStateException("unreadable count in the REQ-DATA-020 table: " + line, e);
    }
  }

  private static int indexOf(List<String> lines, int from, Predicate<String> matches) {
    for (int i = from; i < lines.size(); i++) {
      if (matches.test(lines.get(i))) {
        return i;
      }
    }
    throw new IllegalStateException("REQ-DATA-020 has no module table in " + SPEC);
  }

  private static Map<String, String> ownersIn(List<SpecRow> rows) {
    Map<String, String> owners = new TreeMap<>();
    for (SpecRow row : rows) {
      for (String table : row.tables()) {
        owners.put(table, row.module());
      }
    }
    return owners;
  }

  private static Set<String> miscounted(List<SpecRow> rows) {
    Set<String> modules = new TreeSet<>();
    for (SpecRow row : rows) {
      if (row.count() != row.tables().size()) {
        modules.add(row.module());
      }
    }
    return modules;
  }

  private static Set<String> listedTwice(List<SpecRow> rows) {
    Set<String> seen = new TreeSet<>();
    Set<String> twice = new TreeSet<>();
    for (SpecRow row : rows) {
      for (String table : row.tables()) {
        if (!seen.add(table)) {
          twice.add(table);
        }
      }
    }
    return twice;
  }
}
