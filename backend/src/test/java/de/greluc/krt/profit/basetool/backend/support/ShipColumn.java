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

import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A column of the {@code ship} table a test reads, each through a fixed query of its own; the
 * column's Java type is {@code T}.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class ShipColumn<T> {

  /** Whether the ship is fitted. */
  public static final ShipColumn<Boolean> FITTED =
      new ShipColumn<>("SELECT fitted FROM ship WHERE id = ?", Boolean.class);

  /** The row's optimistic-lock version. */
  public static final ShipColumn<Long> VERSION =
      new ShipColumn<>("SELECT version FROM ship WHERE id = ?", Long.class);

  /** The location's id. */
  public static final ShipColumn<UUID> LOCATION =
      new ShipColumn<>("SELECT location_id FROM ship WHERE id = ?", UUID.class);

  /** The owning org unit's id. */
  public static final ShipColumn<UUID> ORG_UNIT =
      new ShipColumn<>("SELECT owning_org_unit_id FROM ship WHERE id = ?", UUID.class);

  /** The owning org unit's own counter. */
  public static final ShipColumn<Long> ORG_UNIT_VERSION =
      new ShipColumn<>("SELECT owning_org_unit_version FROM ship WHERE id = ?", Long.class);

  /** The origin, as the name of its {@code ShipOrigin} constant. */
  public static final ShipColumn<String> ORIGIN =
      new ShipColumn<>("SELECT origin FROM ship WHERE id = ?", String.class);

  /** Whether the origin is locked against the reconciler. */
  public static final ShipColumn<Boolean> ORIGIN_LOCKED =
      new ShipColumn<>("SELECT origin_locked FROM ship WHERE id = ?", Boolean.class);

  /** The query selecting the column of the ship whose id it binds. */
  private final String query;

  /** The column's Java type. */
  private final Class<T> type;

  /**
   * Reads this column of one ship row.
   *
   * @param jdbc the test's JDBC template
   * @param ship the ship's id
   * @return the stored value, or {@code null} for SQL {@code NULL}
   */
  public @Nullable T read(@NotNull JdbcTemplate jdbc, @NotNull UUID ship) {
    return jdbc.queryForObject(query, type, ship);
  }
}
