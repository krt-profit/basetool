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

package de.greluc.krt.profit.basetool.backend.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.sql.DataSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * Verifies that V518 recovers a replaced output name from the held rows of its name key, only where
 * the rows that name an item name one, no active blueprint carries the name and the item's
 * blueprints make one product (REQ-P4K-079).
 */
@SpringBootTest
class V518BlueprintFormerNameRecoveryMigrationTest {

  @Autowired private DataSource dataSource;

  @Test
  void recoversANameWhoseRowsNameOneItem_andLeavesOutEveryOtherKey() throws Exception {
    String tag = UUID.randomUUID().toString().substring(0, 8);
    try (Connection connection = dataSource.getConnection()) {
      connection.setAutoCommit(false);
      UUID owner = owner(connection);
      UUID otherOwner = owner(connection);

      UUID suit = item(connection);
      blueprint(connection, "New Suit " + tag, suit, UUID.randomUUID());
      held(connection, owner, "Old Suit " + tag, suit);
      held(connection, otherOwner, "Old Suit " + tag, null);

      UUID helmet = item(connection);
      blueprint(connection, "New Helmet " + tag, helmet, UUID.randomUUID());
      alias(connection, "Old Helmet " + tag, helmet);

      UUID arms = item(connection);
      UUID legs = item(connection);
      blueprint(connection, "New Arms " + tag, arms, UUID.randomUUID());
      held(connection, owner, "Old Arms " + tag, arms);
      held(connection, otherOwner, "Old Arms " + tag, legs);

      UUID core = item(connection);
      blueprint(connection, "New Core " + tag, core, UUID.randomUUID());
      blueprint(connection, "Old Core " + tag, item(connection), UUID.randomUUID());
      held(connection, owner, "Old Core " + tag, core);

      UUID backpack = item(connection);
      blueprint(connection, "New Backpack " + tag, backpack, UUID.randomUUID());
      blueprint(connection, "New Backpack Variant " + tag, backpack, UUID.randomUUID());
      held(connection, owner, "Old Backpack " + tag, backpack);

      ScriptUtils.executeSqlScript(
          connection,
          new ClassPathResource(
              "db/migration/V518__recover_blueprint_former_names_from_held_items.sql"));

      List<String> kept = new ArrayList<>();
      try (PreparedStatement select =
          connection.prepareStatement(
              "SELECT b.output_name, f.name FROM blueprint_former_name f"
                  + " JOIN blueprint b ON b.id = f.blueprint_id WHERE b.output_name LIKE ?")) {
        select.setString(1, "% " + tag);
        try (var rows = select.executeQuery()) {
          while (rows.next()) {
            kept.add(rows.getString(1) + " <- " + rows.getString(2));
          }
        }
      }
      assertThat(kept)
          .containsExactlyInAnyOrder(
              "New Suit " + tag + " <- Old Suit " + tag,
              "New Helmet " + tag + " <- Old Helmet " + tag);
      connection.rollback();
    }
  }

  private static @NotNull UUID owner(@NotNull Connection connection) throws SQLException {
    UUID id = UUID.randomUUID();
    try (PreparedStatement insert =
        connection.prepareStatement("INSERT INTO app_user (id, username) VALUES (?, ?)")) {
      insert.setObject(1, id);
      insert.setString(2, "v518-" + id);
      insert.executeUpdate();
    }
    return id;
  }

  private static @NotNull UUID item(@NotNull Connection connection) throws SQLException {
    UUID id = UUID.randomUUID();
    try (PreparedStatement insert =
        connection.prepareStatement(
            "INSERT INTO game_item (id, name, kind) VALUES (?, ?, 'ARMOR')")) {
      insert.setObject(1, id);
      insert.setString(2, "V518 item " + id);
      insert.executeUpdate();
    }
    return id;
  }

  private static void blueprint(
      @NotNull Connection connection,
      @NotNull String outputName,
      @NotNull UUID outputItem,
      @NotNull UUID producedItemGuid)
      throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(
            "INSERT INTO blueprint (id, scwiki_uuid, output_name, output_item_id,"
                + " produced_item_guid) VALUES (?, ?, ?, ?, ?)")) {
      insert.setObject(1, UUID.randomUUID());
      insert.setObject(2, UUID.randomUUID());
      insert.setString(3, outputName);
      insert.setObject(4, outputItem);
      insert.setObject(5, producedItemGuid);
      insert.executeUpdate();
    }
  }

  private static void held(
      @NotNull Connection connection,
      @NotNull UUID owner,
      @NotNull String productName,
      @Nullable UUID outputItem)
      throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(
            "INSERT INTO personal_blueprint (id, owner_user_id, product_key, product_name,"
                + " output_item_id) VALUES (?, ?, ?, ?, ?)")) {
      insert.setObject(1, UUID.randomUUID());
      insert.setObject(2, owner);
      insert.setString(3, productName.toLowerCase(Locale.ROOT));
      insert.setString(4, productName);
      insert.setObject(5, outputItem);
      insert.executeUpdate();
    }
  }

  private static void alias(
      @NotNull Connection connection, @NotNull String productName, @NotNull UUID outputItem)
      throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(
            "INSERT INTO blueprint_external_alias (id, source_system, external_name, product_key,"
                + " product_name, output_item_id) VALUES (?, 'SCMDB', ?, ?, ?, ?)")) {
      insert.setObject(1, UUID.randomUUID());
      insert.setString(2, productName + " <EM4>[BP]</EM4>");
      insert.setString(3, productName.toLowerCase(Locale.ROOT));
      insert.setString(4, productName);
      insert.setObject(5, outputItem);
      insert.executeUpdate();
    }
  }
}
