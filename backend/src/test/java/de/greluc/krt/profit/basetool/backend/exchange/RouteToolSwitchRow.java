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

package de.greluc.krt.profit.basetool.backend.exchange;

import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/** The stored switch of the route tool as a test found it, version included. */
public final class RouteToolSwitchRow {

  /** The key of the switch. */
  public static final String KEY = "traderoutes.enabled";

  private final JdbcTemplate jdbc;
  private final Map<String, Object> found;

  /**
   * Reads the switch.
   *
   * @param jdbc reads and writes the row
   */
  public RouteToolSwitchRow(@NotNull JdbcTemplate jdbc) {
    this.jdbc = jdbc;
    found =
        jdbc.queryForMap(
            "SELECT setting_value, version FROM system_setting WHERE setting_key = ?", KEY);
  }

  /** Puts the value and the version back, so that a test after this one finds a fresh row. */
  public void restore() {
    jdbc.update(
        "UPDATE system_setting SET setting_value = ?, version = ? WHERE setting_key = ?",
        found.get("setting_value"),
        found.get("version"),
        KEY);
  }
}
