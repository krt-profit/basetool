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

package de.greluc.krt.profit.basetool.testsupport.e2e;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;

/**
 * Every JDBC statement the E2E stack's seeder runs beside its SQL seed scripts, as fixed text whose
 * values are bound (REQ-OPS-067).
 *
 * <p>{@code BackendSeeder} prepares these statements, and the backend's {@code E2eSeedSchemaTest}
 * runs each once on the migrated schema, in declaration order: a statement that reads or changes a
 * row follows the statement that writes it.
 */
@RequiredArgsConstructor
public enum E2eSeedStatement {

  /** Stores a role of an account in {@code user_roles}; binds the role code, then the username. */
  STORED_ROLE_GRANT(
      "INSERT INTO user_roles (user_id, role_id) SELECT u.id, r.id FROM app_user u"
          + " JOIN role r ON r.code = ? WHERE u.username = ? ON CONFLICT DO NOTHING"),

  /** Reads whether an account holds a stored role; binds the username, then the role code. */
  STORED_ROLE_HELD(
      "SELECT 1 FROM user_roles ur JOIN app_user u ON u.id = ur.user_id"
          + " JOIN role r ON r.id = ur.role_id WHERE u.username = ? AND r.code = ?"),

  /** Inserts an outpost forced visible by its override; binds its id, its P4K GUID and its name. */
  VISIBLE_STARMAP_OBJECT(
      "INSERT INTO starmap_object (id, p4k_uuid, type, name, visibility_override)"
          + " VALUES (?, ?, 'OUTPOST', ?, 'VISIBLE')"),

  /** Reads the id of a game item by its name; binds the name. */
  GAME_ITEM_BY_NAME("SELECT id FROM game_item WHERE name = ? LIMIT 1"),

  /** Inserts a generic game item unless it exists; binds its id and its name. */
  GENERIC_GAME_ITEM(
      "INSERT INTO game_item (id, name, kind) VALUES (?, ?, 'GENERIC') ON CONFLICT DO NOTHING"),

  /**
   * Inserts a blueprint available by default unless it exists; binds its id, its SC Wiki UUID, the
   * id of the item it outputs and the output's name.
   */
  DEFAULT_BLUEPRINT(
      "INSERT INTO blueprint (id, scwiki_uuid, output_item_id, output_name,"
          + " is_available_by_default) VALUES (?, ?, ?, ?, TRUE) ON CONFLICT DO NOTHING"),

  /**
   * Inserts a blueprint's first ingredient, one SCU of a material, unless it exists; binds its id,
   * the blueprint's id and the material's id.
   */
  RESOURCE_INGREDIENT(
      "INSERT INTO blueprint_ingredient (id, blueprint_id, order_index, kind, material_id,"
          + " quantity_scu) VALUES (?, ?, 0, 'RESOURCE', ?, 1.0) ON CONFLICT DO NOTHING"),

  /**
   * Inserts a generic game item of a P4K type and sub-type unless it exists; binds its id, its
   * name, the type and the sub-type.
   */
  STOCKABLE_GAME_ITEM(
      "INSERT INTO game_item (id, name, kind, wiki_type, wiki_sub_type)"
          + " VALUES (?, ?, 'GENERIC', ?, ?) ON CONFLICT DO NOTHING"),

  /** Inserts a ship part of the game files; binds its id, its name, its type and its subtype. */
  GAME_FILE_PART(
      "INSERT INTO game_item (id, name, kind, p4k_uuid, p4k_type, p4k_sub_type)"
          + " VALUES (?, ?, 'VEHICLE_ITEM', gen_random_uuid(), ?, ?)"),

  /**
   * Makes a game item a ship component; binds the SC Wiki type, the size, the grade and the item's
   * id.
   */
  SHIP_COMPONENT(
      "UPDATE game_item SET kind = 'VEHICLE_ITEM', wiki_type = ?, size_class = ?,"
          + " grade = ? WHERE id = ?"),

  /** Sets a game item's component class; binds the class, then the item's id. */
  ITEM_CLASS("UPDATE game_item SET item_class = ? WHERE id = ?"),

  /** Inserts a visible ship type the game files list; binds its id, its name and its P4K GUID. */
  LISTED_SHIP_TYPE(
      "INSERT INTO ship_type (id, version, created_at, updated_at, name, hidden,"
          + " p4k_uuid) VALUES (?, 0, now(), now(), ?, false, ?)"),

  /**
   * Inserts a top-level port of a ship type's default loadout; binds its id, the ship type's id,
   * its position, its name, its port type and the id of the item of the game files it holds.
   */
  SHIP_LOADOUT_PORT(
      "INSERT INTO ship_type_loadout_port (id, ship_type_id, position, name, types, flags,"
          + " port_tags, required_tags, item_guid, game_item_id)"
          + " SELECT ?, ?, ?, ?, ARRAY[?], '{}', '{}', '{}', part.p4k_uuid, part.id"
          + " FROM game_item part WHERE part.id = ?"),

  /**
   * Inserts a port below another port of a ship type's default loadout; binds its id, its name, its
   * port type, the id of the item of the game files it holds and the id of the port above.
   */
  NESTED_SHIP_LOADOUT_PORT(
      "INSERT INTO ship_type_loadout_port (id, ship_type_id, parent_id, position, name, types,"
          + " flags, port_tags, required_tags, item_guid, game_item_id)"
          + " SELECT ?, above.ship_type_id, above.id, 0, ?, ARRAY[?], '{}', '{}', '{}',"
          + " part.p4k_uuid, part.id FROM game_item part, ship_type_loadout_port above"
          + " WHERE part.id = ? AND above.id = ?"),

  /**
   * Inserts a blueprint of the game files; binds its id, its P4K GUID, the id of the item it
   * outputs and its name.
   */
  GAME_FILE_BLUEPRINT(
      "INSERT INTO blueprint (id, p4k_uuid, output_item_id, output_name) VALUES (?, ?, ?, ?)"),

  /**
   * Inserts the one recipe position of a blueprint that takes a quality; binds its id and the
   * blueprint's id.
   */
  RECIPE_QUALITY(
      "INSERT INTO blueprint_requirement_modifier (id, blueprint_id, order_index, property_key,"
          + " value_kind, quality_min, quality_max, modifier_at_min_quality,"
          + " modifier_at_max_quality, recipe_tier_index, recipe_root, recipe_option_path)"
          + " VALUES (?, ?, 0, 'weapon_damage', 'MULTIPLIER', 0, 1000, 0.8, 1.2, 0, 'MANDATORY',"
          + " '{0}')"),

  /** Takes a ship type out of the game files by clearing its P4K GUID; binds its id. */
  SHIP_TYPE_OUT_OF_GAME_FILES("UPDATE ship_type SET p4k_uuid = NULL WHERE id = ?"),

  /** Hides a ship type; binds its id. */
  HIDDEN_SHIP_TYPE("UPDATE ship_type SET hidden = true WHERE id = ?"),

  /** Makes a ship type a concept ship through the administrator's override; binds its id. */
  CONCEPT_SHIP_TYPE("UPDATE ship_type SET concept_override = 'CONCEPT_SHIP' WHERE id = ?"),

  /**
   * Records a client as the creator of a job order and the last writer of its comment; binds the
   * client id, the comment, the client id again and the order's id.
   */
  JOB_ORDER_CLIENT_ORIGIN(
      "UPDATE job_order SET created_by_client_id = ?, comment = ?,"
          + " comment_client_id = ?, comment_version = comment_version + 1"
          + " WHERE id = ?"),

  /**
   * Records a client on every money-target change of a job order; binds the client id and the
   * order's id.
   */
  JOB_ORDER_TARGET_CHANGES_CLIENT(
      "UPDATE job_order_money_target_change SET client_id = ? WHERE order_id = ?"),

  /** Inserts a visible terminal unless it exists; binds its id and its name. */
  SELL_TERMINAL(
      "INSERT INTO terminal (id, name, hidden) VALUES (?, ?, false) ON CONFLICT DO NOTHING"),

  /**
   * Inserts a sale price of 500 for a material at a terminal unless it exists; binds its id, the
   * material's id and the terminal's id.
   */
  SELL_PRICE(
      "INSERT INTO material_price (id, material_id, terminal_id, price_sell,"
          + " inventory_grade_sell)"
          + " VALUES (?, ?, ?, 500, 4) ON CONFLICT DO NOTHING"),

  /** Inserts a visible terminal; binds its id and its name. */
  TERMINAL("INSERT INTO terminal (id, name, hidden) VALUES (?, ?, false)"),

  /**
   * Inserts a terminal's prices for a material; binds its id, the material's id, the terminal's id,
   * the sale price, the sell side's inventory grade, the purchase price and the buy side's
   * inventory grade.
   */
  TERMINAL_PRICE(
      "INSERT INTO material_price (id, material_id, terminal_id, price_sell,"
          + " inventory_grade_sell, price_buy, inventory_grade_buy) VALUES (?, ?, ?, ?, ?, ?, ?)");

  /** The statement's text, with a {@code ?} for each bound value. */
  @Getter private final @NotNull String sql;
}
