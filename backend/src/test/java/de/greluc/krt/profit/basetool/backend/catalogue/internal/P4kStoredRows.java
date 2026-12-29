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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The rows an import wrote, for telling what another one did to them. Versions, origins and the
 * columns every import writes anew do not count, and of a time only whether there is one.
 */
final class P4kStoredRows {

  /** The tables of a run itself, of other parts of the backend and of what a run tells by. */
  private static final String OTHER_TABLES =
      "^(p4k_import.*|p4k_review.*|p4k_correction.*|.*_loadout_digest"
          + "|loadout_status_recheck|external_sync_report|.*audit.*|flyway.*|spring_session.*)$";

  /** The columns that say when, how often and by whom a row was written. */
  private static final String WRITTEN = "^(version|created_at|updated_at|.*origin.*)$";

  /** What the name of a column that holds a time ends with. */
  private static final String TIME = "_at";

  /** What stands for any time. */
  private static final String TIMED = "<time>";

  /** The columns that name the row a new one belongs to, whose id is new as well. */
  private static final String PARENTS = "^(requirement_group_id|parent_id)$";

  /** The origin of a value within a JSON column. */
  private static final Pattern ORIGIN = Pattern.compile("\"\\w*[oO]rigin\": (null|\"[A-Z]+\"),? ?");

  /** What a null is printed as. */
  private static final String NULL = "null";

  /** The brackets of an array of the database. */
  private static final Pattern ARRAY = Pattern.compile("^\\{|}$");

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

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
    row.forEach((column, value) ->
        texts.put(column, column.endsWith(TIME) && value != null ? TIMED : text(value)));
    return texts;
  }

  @NotNull
  private static String text(@Nullable Object value) {
    return value instanceof byte[] bytes
        ? HexFormat.of().formatHex(bytes)
        : ORIGIN.matcher(String.valueOf(value)).replaceAll("");
  }

  @NotNull
  private Map<String, String> kept(@NotNull String table, @NotNull Map<String, String> row) {
    Map<String, String> kept = new LinkedHashMap<>(row);
    kept.keySet()
        .removeIf(column ->
            column.matches(WRITTEN)
                || column.matches(PARENTS)
                || moving.contains(table + "." + column));
    return kept;
  }

  /**
   * Compares what is stored now with these rows.
   *
   * @return the tables that changed, each with its difference
   */
  @NotNull
  List<Difference> differences() {
    Map<String, List<Map<String, String>>> now = read();
    return rows.entrySet().stream()
        .map(table -> Difference.of(table.getKey(), table.getValue(), now.get(table.getKey())))
        .filter(difference -> difference.gone() + difference.come() > 0)
        .toList();
  }

  /**
   * How a table changed.
   *
   * @param table the table
   * @param gone how many rows are no longer stored as they were
   * @param come how many rows were not stored before
   * @param stated the values that were not stored before, without nulls, by column and by place
   *     within a JSON column
   * @param emptied the columns and places that lost a value
   */
  record Difference(
      @NotNull String table,
      int gone,
      int come,
      @NotNull Map<String, Set<String>> stated,
      @NotNull Set<String> emptied) {

    @NotNull
    private static Difference of(
        @NotNull String table,
        @NotNull List<Map<String, String>> before,
        @NotNull List<Map<String, String>> now) {
      List<Map<String, String>> gone = without(before, now);
      List<Map<String, String>> come = without(now, before);
      Map<String, Set<String>> stated = new TreeMap<>();
      Set<String> emptied = new TreeSet<>();
      Map<String, List<String>> then = values(gone);
      Map<String, List<String>> current = values(come);
      current.forEach((place, values) -> {
        List<String> added = without(values, then.getOrDefault(place, List.of()));
        if (!added.isEmpty()) {
          stated.put(place, new TreeSet<>(added));
        }
      });
      then.forEach((place, values) -> {
        if (current.getOrDefault(place, List.of()).size() < values.size()) {
          emptied.add(place);
        }
      });
      return new Difference(table, gone.size(), come.size(), stated, emptied);
    }

    /** What of a list is left when each of the others takes one equal entry away. */
    @NotNull
    private static <T> List<T> without(@NotNull List<T> entries, @NotNull List<T> others) {
      Map<T, Long> known =
          others.stream()
              .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
      return entries.stream().filter(entry -> known.merge(entry, -1L, Long::sum) < 0).toList();
    }

    /** The stated values of some rows by column and by place within a JSON column. */
    @NotNull
    private static Map<String, List<String>> values(@NotNull List<Map<String, String>> rows) {
      Map<String, List<String>> values = new TreeMap<>();
      rows.forEach(row -> row.forEach((column, value) -> collect(column, value, values)));
      return values;
    }

    private static void collect(
        @NotNull String column, @NotNull String value, @NotNull Map<String, List<String>> values) {
      if (value.startsWith("{") || value.startsWith("[")) {
        try {
          collect(column, MAPPER.readTree(value), values);
        } catch (JacksonException _) {
          for (String entry : ARRAY.matcher(value).replaceAll("").split(",")) {
            values.computeIfAbsent(column, _ -> new ArrayList<>()).add(entry);
          }
        }
      } else if (!value.isEmpty() && !NULL.equals(value)) {
        values.computeIfAbsent(column, _ -> new ArrayList<>()).add(value);
      }
    }

    private static void collect(
        @NotNull String place, @NotNull JsonNode node, @NotNull Map<String, List<String>> values) {
      if (node.isObject()) {
        node.properties()
            .forEach(field -> collect(place + "." + field.getKey(), field.getValue(), values));
      } else if (node.isArray()) {
        node.forEach(entry -> collect(place, entry, values));
      } else {
        collect(place, node.asString(), values);
      }
    }

    @Override
    @NotNull
    public String toString() {
      return "%s: %d rows gone, %d come, empties %s, states %s"
          .formatted(table, gone, come, emptied, P4kFaultPlan.shorten(stated.toString()));
    }
  }
}
