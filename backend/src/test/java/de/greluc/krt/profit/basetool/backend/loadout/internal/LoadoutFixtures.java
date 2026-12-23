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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Seeds port trees and reads the audit rows the loadout tests rank on. */
@RequiredArgsConstructor
final class LoadoutFixtures {

  private final JdbcTemplate jdbc;

  /**
   * Builds the fixtures on the application's database.
   *
   * @param context the test's application context
   * @return the fixtures
   */
  static @NotNull LoadoutFixtures of(@NotNull ApplicationContext context) {
    return new LoadoutFixtures(context.getBean(JdbcTemplate.class));
  }

  /**
   * Stores a port tree of one port for a ship type, so that its ships carry loadouts.
   *
   * @param type the saved ship type
   * @return the ship type
   */
  @NotNull
  ShipType withPorts(@NotNull ShipType type) {
    withPort(type, "hardpoint_shield");
    return type;
  }

  /**
   * Stores one more shield port of a ship type.
   *
   * @param type the saved ship type
   * @param name the port's name
   */
  void withPort(@NotNull ShipType type, @NotNull String name) {
    jdbc.update(
        "INSERT INTO ship_type_loadout_port (id, ship_type_id, position, name, types, flags,"
            + " port_tags, required_tags) VALUES (?, ?, (SELECT count(*) FROM"
            + " ship_type_loadout_port WHERE ship_type_id = ?), ?, '{Shield}', '{}', '{}', '{}')",
        UUID.randomUUID(),
        type.getId(),
        type.getId(),
        name);
  }

  /**
   * Removes the port tree of a ship type, as an import that no longer lists it does.
   *
   * @param type the ship type
   */
  void dropPorts(@NotNull ShipType type) {
    jdbc.update("DELETE FROM ship_type_loadout_port WHERE ship_type_id = ?", type.getId());
  }

  /**
   * Reads the audit rows of the loadout area that name a member as their target.
   *
   * @param memberId the member
   * @return the rows, oldest first
   */
  @NotNull
  List<Map<String, Object>> audits(@NotNull UUID memberId) {
    return jdbc.queryForList(
        "SELECT * FROM audit_event WHERE domain = 'LOADOUT' AND target_user_id = ?"
            + " ORDER BY occurred_at, id",
        memberId);
  }

  /**
   * Builds the names {@code Fit 1} to {@code Fit n}.
   *
   * @param count how many names
   * @return the names
   */
  static @NotNull List<String> names(int count) {
    return IntStream.rangeClosed(1, count).mapToObj(number -> "Fit " + number).toList();
  }
}
