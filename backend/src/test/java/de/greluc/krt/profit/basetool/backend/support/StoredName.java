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

/**
 * A column that keeps a person's name, or the text naming an actor, past the account it came from,
 * each read through a fixed query that binds the row's id.
 */
@RequiredArgsConstructor
public enum StoredName {
  AUDIT_SUBJECT_LABEL("SELECT subject_label FROM audit_event WHERE id = ?"),
  AUDIT_ACTOR("SELECT actor_handle FROM audit_event WHERE id = ?"),
  BANK_AUDIT_ACTOR("SELECT actor_handle FROM bank_audit_event WHERE id = ?"),
  BANK_TRANSACTION_COUNTERPARTY("SELECT counterparty_handle FROM bank_transaction WHERE id = ?"),
  BANK_REQUEST_REQUESTER("SELECT requester_handle FROM bank_booking_request WHERE id = ?"),
  BANK_REQUEST_COUNTERPARTY("SELECT counterparty_handle FROM bank_booking_request WHERE id = ?"),
  BANK_REQUEST_DECIDER("SELECT decider_handle FROM bank_booking_request WHERE id = ?"),
  BANK_REQUEST_OWNER_APPROVER(
      "SELECT owner_approval_granted_by_handle FROM bank_booking_request WHERE id = ?"),
  BANK_HOLDER("SELECT handle FROM bank_holder WHERE id = ?"),
  JOB_ORDER_REQUESTER("SELECT handle FROM job_order WHERE id = ?"),
  MATERIAL_HANDOVER_RECIPIENT("SELECT recipient_handle FROM job_order_handover WHERE id = ?"),
  MATERIAL_HANDOVER_GIVER("SELECT handing_over_handle FROM job_order_handover WHERE id = ?"),
  ITEM_HANDOVER_RECIPIENT("SELECT recipient_handle FROM job_order_item_handover WHERE id = ?"),
  ITEM_HANDOVER_GIVER("SELECT handing_over_handle FROM job_order_item_handover WHERE id = ?"),
  MONEY_HOLDER_NAME("SELECT accountless_name FROM job_order_money_holder WHERE id = ?"),
  NOTIFICATION_PARAMS("SELECT params FROM notification WHERE id = ?"),
  DEFAULT_BLUEPRINT_CREATOR("SELECT created_by FROM default_blueprint WHERE id = ?");

  /** The query selecting the column of the row whose id it binds. */
  private final String query;

  /**
   * Reads this column of one row.
   *
   * @param jdbc the test's JDBC template
   * @param id the row's id
   * @return the stored text, or {@code null} for SQL {@code NULL}
   */
  public @Nullable String read(@NotNull JdbcTemplate jdbc, @NotNull UUID id) {
    return jdbc.queryForObject(query, String.class, id);
  }
}
