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

import static de.greluc.krt.profit.basetool.testsupport.e2e.E2eSeedStatement.JOB_ORDER_CLIENT_ORIGIN;
import static de.greluc.krt.profit.basetool.testsupport.e2e.E2eSeedStatement.JOB_ORDER_TARGET_CHANGES_CLIENT;
import static de.greluc.krt.profit.basetool.testsupport.e2e.E2eSeedStatement.STORED_ROLE_GRANT;

import de.greluc.krt.profit.basetool.testsupport.e2e.E2eSeedStatement;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Runs every statement of {@link E2eSeedStatement} once on a database seeded as the E2E stack's
 * base, in declaration order, each bound to the rows the statements before it wrote (REQ-OPS-067).
 *
 * <p>A write changes exactly one row, except the writes of {@link #NO_ROW_ON_THE_BASE}.
 */
final class E2eSeedStatementRunner {

  /**
   * The writes whose rows the stack base does not hold: the running backend writes the roles, the
   * stack creates its job orders through the REST API.
   */
  private static final Set<E2eSeedStatement> NO_ROW_ON_THE_BASE =
      EnumSet.of(STORED_ROLE_GRANT, JOB_ORDER_CLIENT_ORIGIN, JOB_ORDER_TARGET_CHANGES_CLIENT);

  private static final String A_MATERIAL_OF_THE_BASE =
      "SELECT id FROM material ORDER BY id LIMIT 1";

  private static final UUID GAME_ITEM_ID = UUID.fromString("0e2e0000-0000-4000-8000-00000000f101");

  private static final UUID BLUEPRINT_ID = UUID.fromString("0e2e0000-0000-4000-8000-00000000f102");

  private static final UUID SHIP_TYPE_ID = UUID.fromString("0e2e0000-0000-4000-8000-00000000f103");

  private static final UUID SELL_TERMINAL_ID =
      UUID.fromString("0e2e0000-0000-4000-8000-00000000f104");

  private static final UUID TERMINAL_ID = UUID.fromString("0e2e0000-0000-4000-8000-00000000f105");

  private static final UUID ABSENT_JOB_ORDER_ID =
      UUID.fromString("0e2e0000-0000-4000-8000-00000000f106");

  private static final UUID LOADOUT_PORT_ID =
      UUID.fromString("0e2e0000-0000-4000-8000-00000000f107");

  private static final UUID PART_ID = UUID.fromString("0e2e0000-0000-4000-8000-00000000f108");

  private static final String GAME_ITEM = "E2E Check Widget";

  private static final String ACCOUNT = "test-member";

  private static final String ROLE = "KRT_MEMBER";

  private static final String CLIENT = "e2e-check-client";

  private E2eSeedStatementRunner() {}

  /**
   * Runs every seeder statement once, in declaration order.
   *
   * @param superuser an autocommit connection of the database superuser to a copy of the stack base
   * @throws AssertionError naming the statement when it fails, or when a write changes another
   *     number of rows than expected; or when the stack base holds no material
   * @throws SQLException when the material of the stack base cannot be read
   */
  static void runAll(@NotNull Connection superuser) throws SQLException {
    UUID material = aMaterialOfTheBase(superuser);
    for (E2eSeedStatement statement : E2eSeedStatement.values()) {
      run(
          superuser,
          "E2eSeedStatement." + statement.name(),
          statement.getSql(),
          valuesOf(statement, material),
          NO_ROW_ON_THE_BASE.contains(statement) ? 0 : 1);
    }
  }

  /**
   * Runs one statement with its values and checks the rows a write changes.
   *
   * @param superuser an autocommit connection of the database superuser
   * @param name the statement's name, named in a failure
   * @param sql the statement's text
   * @param values the values of its parameters, in order
   * @param changes the number of rows the statement changes when it is a write
   * @throws AssertionError naming the statement when it fails, or when a write changes another
   *     number of rows
   */
  static void run(
      @NotNull Connection superuser,
      @NotNull String name,
      @NotNull String sql,
      @NotNull List<Object> values,
      int changes) {
    boolean query;
    int changed;
    try (PreparedStatement prepared = superuser.prepareStatement(sql)) {
      for (int index = 0; index < values.size(); index++) {
        prepared.setObject(index + 1, values.get(index));
      }
      query = prepared.execute();
      changed = prepared.getUpdateCount();
    } catch (SQLException failure) {
      throw new AssertionError(
          name + " fails on the migrated schema: " + failure.getMessage() + "\n" + sql, failure);
    }
    if (!query && changed != changes) {
      throw new AssertionError(
          name + " changed " + changed + " rows on the stack base, not " + changes + "\n" + sql);
    }
  }

  /**
   * Binds a statement to the stack base and to the rows the statements before it wrote.
   *
   * @param statement the statement
   * @param material a material of the stack base
   * @return the values of its parameters, in order
   */
  private static List<Object> valuesOf(E2eSeedStatement statement, UUID material) {
    return switch (statement) {
      case STORED_ROLE_GRANT -> List.of(ROLE, ACCOUNT);
      case STORED_ROLE_HELD -> List.of(ACCOUNT, ROLE);
      case VISIBLE_STARMAP_OBJECT ->
          List.of(UUID.randomUUID(), UUID.randomUUID(), "E2E Check Outpost");
      case GAME_ITEM_BY_NAME -> List.of(GAME_ITEM);
      case GENERIC_GAME_ITEM -> List.of(GAME_ITEM_ID, GAME_ITEM);
      case DEFAULT_BLUEPRINT -> List.of(BLUEPRINT_ID, UUID.randomUUID(), GAME_ITEM_ID, GAME_ITEM);
      case RESOURCE_INGREDIENT -> List.of(UUID.randomUUID(), BLUEPRINT_ID, material);
      case STOCKABLE_GAME_ITEM ->
          List.of(UUID.randomUUID(), "E2E Check Railgun", "WeaponPersonal", "Large");
      case GAME_FILE_PART -> List.of(PART_ID, "E2E Check Repeater", "WeaponGun", "Gun");
      case SHIP_COMPONENT -> List.of("QuantumDrive", 2, "A", GAME_ITEM_ID);
      case ITEM_CLASS -> List.of("MILITARY", GAME_ITEM_ID);
      case LISTED_SHIP_TYPE -> List.of(SHIP_TYPE_ID, "E2E Check Ship", UUID.randomUUID());
      case SHIP_LOADOUT_PORT ->
          List.of(LOADOUT_PORT_ID, SHIP_TYPE_ID, 0, "hardpoint_nose", "Turret", PART_ID);
      case NESTED_SHIP_LOADOUT_PORT ->
          List.of(UUID.randomUUID(), "hardpoint_gun", "WeaponGun", PART_ID, LOADOUT_PORT_ID);
      case GAME_FILE_BLUEPRINT ->
          List.of(UUID.randomUUID(), UUID.randomUUID(), GAME_ITEM_ID, GAME_ITEM);
      case RECIPE_QUALITY -> List.of(UUID.randomUUID(), BLUEPRINT_ID);
      case SHIP_TYPE_OUT_OF_GAME_FILES, HIDDEN_SHIP_TYPE, CONCEPT_SHIP_TYPE ->
          List.of(SHIP_TYPE_ID);
      case JOB_ORDER_CLIENT_ORIGIN ->
          List.of(CLIENT, "E2E Check comment", CLIENT, ABSENT_JOB_ORDER_ID);
      case JOB_ORDER_TARGET_CHANGES_CLIENT -> List.of(CLIENT, ABSENT_JOB_ORDER_ID);
      case SELL_TERMINAL -> List.of(SELL_TERMINAL_ID, "E2E Check Sell Terminal");
      case SELL_PRICE -> List.of(UUID.randomUUID(), material, SELL_TERMINAL_ID);
      case TERMINAL -> List.of(TERMINAL_ID, "E2E Check Terminal");
      case TERMINAL_PRICE ->
          List.of(
              UUID.randomUUID(),
              material,
              TERMINAL_ID,
              new BigDecimal("300"),
              true,
              new BigDecimal("100"),
              true);
    };
  }

  private static UUID aMaterialOfTheBase(Connection superuser) throws SQLException {
    try (Statement sql = superuser.createStatement();
        ResultSet row = sql.executeQuery(A_MATERIAL_OF_THE_BASE)) {
      if (!row.next()) {
        throw new AssertionError("the stack base holds no material: " + A_MATERIAL_OF_THE_BASE);
      }
      return row.getObject(1, UUID.class);
    }
  }
}
