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

package de.greluc.krt.profit.basetool.backend.support;

import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The rows a test committed outside a test transaction, removed after each test together with every
 * row that refers to them, so the database all classes of a fork share keeps no leftovers.
 *
 * <p>Register it as an instance field with {@code @RegisterExtension} on a Spring test and record
 * each committed root row. After each test it removes every recorded row and, children before
 * parents and transitively, each row referencing one through a foreign key whose delete rule is not
 * {@code SET NULL} or {@code SET DEFAULT}, in one transaction. A test must therefore never point a
 * shared row at a row it records.
 */
public final class CommittedRows implements AfterEachCallback {

  /** How many levels of referring rows one removal follows before it reports a cycle. */
  private static final int MAX_DEPTH = 16;

  /**
   * The foreign keys a removal follows, as identifiers ready for SQL; column lists keep key order.
   */
  private static final String REFERENCES =
      """
      SELECT quote_ident(parent.relname) AS parent_table,
             quote_ident(child.relname) AS child_table,
             (SELECT string_agg(quote_ident(a.attname), ', ' ORDER BY k.ord)
                FROM unnest(fk.conkey) WITH ORDINALITY k(attnum, ord)
                JOIN pg_attribute a ON a.attrelid = fk.conrelid AND a.attnum = k.attnum)
               AS child_columns,
             (SELECT string_agg(quote_ident(a.attname), ', ' ORDER BY k.ord)
                FROM unnest(fk.confkey) WITH ORDINALITY k(attnum, ord)
                JOIN pg_attribute a ON a.attrelid = fk.confrelid AND a.attnum = k.attnum)
               AS parent_columns
        FROM pg_constraint fk
        JOIN pg_class child ON child.oid = fk.conrelid
        JOIN pg_class parent ON parent.oid = fk.confrelid
        JOIN pg_namespace ns ON ns.oid = child.relnamespace
       WHERE fk.contype = 'f'
         AND fk.confdeltype IN ('a', 'r', 'c')
         AND ns.nspname = current_schema()
       ORDER BY parent.relname, child.relname, fk.conname
      """;

  /** The recorded rows' ids, by the table they lie in. */
  private final Map<Table, Set<UUID>> recorded = new EnumMap<>(Table.class);

  /**
   * Records a committed org unit.
   *
   * @param id the unit's id
   * @return the same id
   */
  @NotNull
  public UUID orgUnit(@NotNull UUID id) {
    return record(Table.ORG_UNIT, id);
  }

  /**
   * Records a committed account.
   *
   * @param id the account's id
   * @return the same id
   */
  @NotNull
  public UUID user(@NotNull UUID id) {
    return record(Table.USER, id);
  }

  /**
   * Records a committed mission; its units go with it.
   *
   * @param id the mission's id
   * @return the same id
   */
  @NotNull
  public UUID mission(@NotNull UUID id) {
    return record(Table.MISSION, id);
  }

  /**
   * Records a committed exchange client; its consents, installations and journal go with it.
   *
   * @param id the client's row id
   * @return the same id
   */
  @NotNull
  public UUID exchangeClient(@NotNull UUID id) {
    return record(Table.EXCHANGE_CLIENT, id);
  }

  /**
   * Records a committed ship type; the ships of it and its catalogue references go with it.
   *
   * @param id the ship type's id
   * @return the same id
   */
  @NotNull
  public UUID shipType(@NotNull UUID id) {
    return record(Table.SHIP_TYPE, id);
  }

  /**
   * Records a committed material.
   *
   * @param id the material's id
   * @return the same id
   */
  @NotNull
  public UUID material(@NotNull UUID id) {
    return record(Table.MATERIAL, id);
  }

  /**
   * Records a committed game item.
   *
   * @param id the game item's id
   * @return the same id
   */
  @NotNull
  public UUID gameItem(@NotNull UUID id) {
    return record(Table.GAME_ITEM, id);
  }

  /**
   * Records a committed storage place; it goes with the starmap object it shares its id with.
   *
   * @param id the place's id
   * @return the same id
   */
  @NotNull
  public UUID place(@NotNull UUID id) {
    return record(Table.STARMAP_OBJECT, id);
  }

  /**
   * Records a committed space station.
   *
   * @param id the station's id
   * @return the same id
   */
  @NotNull
  public UUID spaceStation(@NotNull UUID id) {
    return record(Table.SPACE_STATION, id);
  }

  /**
   * Records a committed terminal.
   *
   * @param id the terminal's id
   * @return the same id
   */
  @NotNull
  public UUID terminal(@NotNull UUID id) {
    return record(Table.TERMINAL, id);
  }

  /**
   * Records a committed orbit; its distances go with it.
   *
   * @param id the orbit's id
   * @return the same id
   */
  @NotNull
  public UUID orbit(@NotNull UUID id) {
    return record(Table.ORBIT, id);
  }

  /**
   * Records a committed star system.
   *
   * @param id the star system's id
   * @return the same id
   */
  @NotNull
  public UUID starSystem(@NotNull UUID id) {
    return record(Table.STAR_SYSTEM, id);
  }

  /**
   * Records a committed bank account that hangs off no recorded unit; its postings, grants and
   * booking requests go with it.
   *
   * @param id the account's id
   * @return the same id
   */
  @NotNull
  public UUID bankAccount(@NotNull UUID id) {
    return record(Table.BANK_ACCOUNT, id);
  }

  /**
   * Records a committed bank holder that belongs to no recorded account; its holder postings go
   * with it.
   *
   * @param id the holder's id
   * @return the same id
   */
  @NotNull
  public UUID bankHolder(@NotNull UUID id) {
    return record(Table.BANK_HOLDER, id);
  }

  /**
   * Records a committed bank transaction; its account and holder legs and its reversals go with it.
   *
   * @param id the transaction's id
   * @return the same id
   */
  @NotNull
  public UUID bankTransaction(@NotNull UUID id) {
    return record(Table.BANK_TRANSACTION, id);
  }

  /**
   * Records a committed recipe without a recorded output item; its ingredients and groups go with
   * it.
   *
   * @param id the recipe's id
   * @return the same id
   */
  @NotNull
  public UUID blueprint(@NotNull UUID id) {
    return record(Table.BLUEPRINT, id);
  }

  /**
   * Records a committed purchasing partner; its deals go with it.
   *
   * @param id the partner's id
   * @return the same id
   */
  @NotNull
  public UUID purchasingPartner(@NotNull UUID id) {
    return record(Table.PURCHASING_PARTNER, id);
  }

  /**
   * Records a committed patch change; its wipe exceptions and relocations go with it.
   *
   * @param id the patch change's id
   * @return the same id
   */
  @NotNull
  public UUID patchChange(@NotNull UUID id) {
    return record(Table.PATCH_CHANGE, id);
  }

  /**
   * Removes every recorded row with the rows that refer to it, then forgets them.
   *
   * @param context the finished test's context, which holds its Spring application context
   * @throws IllegalStateException if referring rows nest deeper than a removal follows
   */
  @Override
  public void afterEach(@NotNull ExtensionContext context) {
    if (recorded.isEmpty()) {
      return;
    }
    try {
      ApplicationContext application = SpringExtension.getApplicationContext(context);
      new Removal(application.getBean(JdbcTemplate.class), references(application))
          .run(application.getBean(TransactionTemplate.class), recorded);
    } finally {
      recorded.clear();
    }
  }

  private UUID record(Table table, UUID id) {
    recorded.computeIfAbsent(table, _ -> new LinkedHashSet<>()).add(id);
    return id;
  }

  private static Map<String, List<Reference>> references(ApplicationContext application) {
    return application
        .getBean(JdbcTemplate.class)
        .query(
            REFERENCES,
            (row, _) ->
                new Reference(
                    row.getString("parent_table"),
                    row.getString("child_table"),
                    row.getString("child_columns"),
                    row.getString("parent_columns")))
        .stream()
        .collect(Collectors.groupingBy(Reference::parentTable));
  }

  /**
   * Selects the rows whose id is one of the given ids, inlined as an array literal: the text of a
   * UUID holds hex digits and dashes only.
   *
   * @param ids the ids
   * @return the predicate
   */
  private static String idIn(Set<UUID> ids) {
    return ids.stream()
        .map(UUID::toString)
        .collect(Collectors.joining(",", "id = ANY ('{", "}'::uuid[])"));
  }

  /**
   * One removal of the recorded rows.
   *
   * @param jdbc the template the rows are read and removed through
   * @param references the foreign keys it follows, by referenced table
   */
  private record Removal(JdbcTemplate jdbc, Map<String, List<Reference>> references) {

    /**
     * Removes the given rows and the rows referring to them in one transaction.
     *
     * @param transactions the template the transaction runs in
     * @param rows the ids of the rows, by the table they lie in
     */
    void run(TransactionTemplate transactions, Map<Table, Set<UUID>> rows) {
      transactions.executeWithoutResult(
          _ -> rows.forEach((table, ids) -> remove(table.sqlName, idIn(ids), 0)));
    }

    /**
     * Removes the rows of a table a predicate selects, after the rows referring to them.
     *
     * @param table the table
     * @param rows the predicate over the table's rows
     * @param depth how many levels of referring rows lie above this one
     */
    private void remove(String table, String rows, int depth) {
      if (depth > MAX_DEPTH) {
        throw new IllegalStateException(
            "Rows referring to " + table + " nest deeper than " + MAX_DEPTH + " levels");
      }
      for (Reference reference : references.getOrDefault(table, List.of())) {
        String referring = reference.referringTo(rows);
        Boolean present =
            jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM %s WHERE %s)"
                    .formatted(reference.childTable(), referring),
                Boolean.class);
        if (Boolean.TRUE.equals(present)) {
          remove(reference.childTable(), referring, depth + 1);
        }
      }
      jdbc.update("DELETE FROM %s WHERE %s".formatted(table, rows));
    }
  }

  /**
   * A table whose rows a test records, by its SQL name, in the order a removal takes them. Bank
   * transactions come first: deleting a unit or member a transaction names as its counterparty
   * would null that name, which {@code chk_bank_transaction_counterparty} refuses.
   */
  @RequiredArgsConstructor
  private enum Table {
    BANK_TRANSACTION("bank_transaction"),
    MISSION("mission"),
    ORG_UNIT("org_unit"),
    USER("app_user"),
    EXCHANGE_CLIENT("exchange_client"),
    SHIP_TYPE("ship_type"),
    MATERIAL("material"),
    GAME_ITEM("game_item"),
    STARMAP_OBJECT("starmap_object"),
    TERMINAL("terminal"),
    SPACE_STATION("space_station"),
    ORBIT("orbit"),
    STAR_SYSTEM("star_system"),
    BANK_ACCOUNT("bank_account"),
    BANK_HOLDER("bank_holder"),
    BLUEPRINT("blueprint"),
    PURCHASING_PARTNER("purchasing_partner"),
    PATCH_CHANGE("patch_change");

    /** The table's name in the schema. */
    private final String sqlName;
  }

  /**
   * One foreign key a removal follows.
   *
   * @param parentTable the referenced table
   * @param childTable the referencing table
   * @param childColumns the referencing columns, comma-separated
   * @param parentColumns the referenced columns, in the same order
   */
  private record Reference(
      String parentTable, String childTable, String childColumns, String parentColumns) {

    /**
     * Selects the child rows that refer to the given parent rows. On a self-reference it leaves out
     * the given rows themselves: their own {@code DELETE} removes them together, and a {@code NO
     * ACTION} key is checked only at the end of that statement.
     *
     * @param rows the predicate over the parent rows
     * @return the predicate over the child rows
     */
    String referringTo(String rows) {
      String referring =
          "(%s) IN (SELECT %s FROM %s WHERE %s)"
              .formatted(childColumns, parentColumns, parentTable, rows);
      return childTable.equals(parentTable)
          ? "%s AND (%s) IS NOT TRUE".formatted(referring, rows)
          : referring;
    }
  }
}
