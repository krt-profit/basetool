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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.P4kCellFaults.Effect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The rows an import wrote, for telling what another one did to them. Versions, times, origins and
 * the columns every import writes anew do not count.
 */
final class P4kStoredRows {

  /** The tables of a run itself, of other parts of the backend and of what a run tells by. */
  private static final String OTHER_TABLES =
      "^(p4k_import.*|p4k_review.*|p4k_correction.*|ship_type_loadout_digest"
          + "|external_sync_report|.*audit.*|flyway.*|spring_session.*)$";

  /** The columns that say when, how often and by whom a row was written. */
  private static final String WRITTEN = "^(version|.*_at|.*origin.*)$";

  /** What a null counts as. */
  private static final String NULL = "null";

  private final JdbcTemplate jdbc;
  private final List<String> tables;
  private final Map<String, List<Map<String, String>>> rows;

  /** The columns every import writes anew, each after its table. */
  private final Set<String> moving = new HashSet<>();

  /**
   * Reads the stored rows.
   *
   * @param jdbc reads the tables
   */
  P4kStoredRows(@NotNull JdbcTemplate jdbc) {
    this.jdbc = jdbc;
    tables =
        jdbc
            .queryForList(
                "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace"
                    + " WHERE c.relkind = 'r' AND n.nspname = current_schema() ORDER BY 1",
                String.class)
            .stream()
            .filter(name -> !name.matches(OTHER_TABLES))
            .filter(name ->
                Boolean.TRUE.equals(
                    jdbc.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM " + name + ")", Boolean.class)))
            .toList();
    rows = read();
  }

  /** Leaves out from now on the ids and what a further import of the same catalogue changed. */
  void ignoreMoved() {
    Map<String, List<Map<String, String>>> now = read();
    rows.forEach((table, before) -> {
      Map<Object, Map<String, String>> byId = new HashMap<>();
      now.get(table).forEach(row -> byId.put(key(row), row));
      for (Map<String, String> row : before) {
        Map<String, String> after = byId.get(key(row));
        row.forEach((column, value) -> {
          if (after != null && !value.equals(after.get(column))) {
            moving.add(table + "." + column);
          }
        });
      }
    });
    tables.forEach(table -> moving.add(table + ".id"));
    rows.replaceAll((table, before) -> before.stream().map(row -> kept(table, row)).toList());
  }

  @NotNull
  private static Object key(@NotNull Map<String, String> row) {
    return row.containsKey("id") ? row.get("id") : row;
  }

  @NotNull
  private Map<String, List<Map<String, String>>> read() {
    Map<String, List<Map<String, String>>> read = new TreeMap<>();
    for (String table : tables) {
      read.put(
          table,
          jdbc.queryForList("SELECT * FROM " + table).stream()
              .map(P4kStoredRows::texts)
              .map(row -> kept(table, row))
              .toList());
    }
    return read;
  }

  @NotNull
  private static Map<String, String> texts(@NotNull Map<String, Object> row) {
    Map<String, String> texts = new LinkedHashMap<>();
    row.forEach((column, value) -> texts.put(column, String.valueOf(value)));
    return texts;
  }

  @NotNull
  private Map<String, String> kept(@NotNull String table, @NotNull Map<String, String> row) {
    Map<String, String> kept = new LinkedHashMap<>(row);
    kept.keySet()
        .removeIf(column -> column.matches(WRITTEN) || moving.contains(table + "." + column));
    return kept;
  }

  /**
   * Compares what is stored now with these rows.
   *
   * @param effect what the changed values may do
   * @param reported whether the run reported an unknown or unreadable value
   * @return the tables that lost what they must keep, each with its changed columns
   */
  @NotNull
  List<String> lost(@NotNull Effect effect, boolean reported) {
    Map<String, List<Map<String, String>>> now = read();
    List<String> lost = new ArrayList<>();
    rows.forEach((table, before) -> {
      Difference difference = Difference.of(before, now.get(table));
      if (difference.isLoss(effect, reported)) {
        lost.add(table + " " + difference);
      }
    });
    return lost;
  }

  /**
   * How a table changed.
   *
   * @param gone how many rows are no longer stored as they were
   * @param come how many rows were not stored before
   * @param changed the columns whose values changed
   * @param emptied the columns that lost a value
   */
  private record Difference(
      int gone, int come, @NotNull Set<String> changed, @NotNull Set<String> emptied) {

    @NotNull
    private static Difference of(
        @NotNull List<Map<String, String>> before, @NotNull List<Map<String, String>> now) {
      List<Map<String, String>> gone = without(before, now);
      List<Map<String, String>> come = without(now, before);
      Set<String> changed = new TreeSet<>();
      Set<String> emptied = new TreeSet<>();
      for (String column : before.getFirst().keySet()) {
        Map<String, Long> then = counted(gone, column);
        Map<String, Long> current = counted(come, column);
        if (!then.equals(current)) {
          changed.add(column);
        }
        if (current.getOrDefault(NULL, 0L) > then.getOrDefault(NULL, 0L)) {
          emptied.add(column);
        }
      }
      return new Difference(gone.size(), come.size(), changed, emptied);
    }

    @NotNull
    private static List<Map<String, String>> without(
        @NotNull List<Map<String, String>> rows, @NotNull List<Map<String, String>> others) {
      Set<Map<String, String>> known = new HashSet<>(others);
      return rows.stream().filter(row -> !known.contains(row)).toList();
    }

    @NotNull
    private static Map<String, Long> counted(
        @NotNull List<Map<String, String>> rows, @NotNull String column) {
      return rows.stream()
          .collect(Collectors.groupingBy(row -> row.get(column), Collectors.counting()));
    }

    private boolean isLoss(@NotNull Effect effect, boolean reported) {
      return switch (effect) {
        case KEEPS -> gone + come > 0;
        case MAY_REPLACE -> false;
        case MAY_BE_UNKNOWN -> gone > come || !emptied.isEmpty() && !reported;
      };
    }
  }
}
