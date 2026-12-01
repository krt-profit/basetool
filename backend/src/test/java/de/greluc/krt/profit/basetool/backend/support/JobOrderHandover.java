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
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/** A kind of job-order handover, each written through a fixed insert of its own table. */
@RequiredArgsConstructor
public enum JobOrderHandover {
  MATERIAL(
      "INSERT INTO job_order_handover (id, job_order_id, handover_time, recipient_handle,"
          + " handing_over_user_id, handing_over_handle, created_at, updated_at, version)"
          + " VALUES (?, ?, now(), ?, ?, ?, now(), now(), 0)"),
  ITEM(
      "INSERT INTO job_order_item_handover (id, job_order_id, handover_time, recipient_handle,"
          + " handing_over_user_id, handing_over_handle, created_at, updated_at, version)"
          + " VALUES (?, ?, now(), ?, ?, ?, now(), now(), 0)");

  /** The insert binding id, order, recipient, handing-over account and handing-over name. */
  private final String statement;

  /**
   * Inserts a handover of this kind, handed over now.
   *
   * @param jdbc the test's JDBC template
   * @param order the job order's id
   * @param recipient the recipient's stored name
   * @param handingOverUser the handing-over account, or {@code null}
   * @param handingOverHandle the handing-over person's stored name, or {@code null}
   * @return the new handover's id
   */
  public @NotNull UUID insert(
      @NotNull JdbcTemplate jdbc,
      @NotNull UUID order,
      @NotNull String recipient,
      @Nullable UUID handingOverUser,
      @Nullable String handingOverHandle) {
    UUID id = UUID.randomUUID();
    jdbc.update(statement, id, order, recipient, handingOverUser, handingOverHandle);
    return id;
  }
}
