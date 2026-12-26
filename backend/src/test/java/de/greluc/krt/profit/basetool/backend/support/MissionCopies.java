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

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Commits missions under ids a test chooses, as copies of one it has. */
public final class MissionCopies {

  private final JdbcTemplate jdbc;
  private final JsonMapper json;
  private final CommittedRows committed;

  /**
   * Uses the application's database.
   *
   * @param context the application under test
   * @param committed takes the copies for the removal after the test
   */
  public MissionCopies(@NotNull ApplicationContext context, @NotNull CommittedRows committed) {
    jdbc = context.getBean(JdbcTemplate.class);
    json = context.getBean(JsonMapper.class);
    this.committed = committed;
  }

  /**
   * Copies a mission's row without its units, participants and routes.
   *
   * @param mission the mission to copy
   * @param id the copy's id
   * @param columns the columns that differ, by their names
   * @return the copy's id
   */
  @NotNull
  public UUID copy(@NotNull UUID mission, @NotNull UUID id, @NotNull Map<String, ?> columns) {
    Map<String, Object> changed = new HashMap<>(columns);
    changed.put("id", id);
    jdbc.update(
        "INSERT INTO mission SELECT (jsonb_populate_record(m, ?::jsonb)).* FROM mission m"
            + " WHERE m.id = ?",
        json.writeValueAsString(changed),
        mission);
    return committed.mission(id);
  }
}
