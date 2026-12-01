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

import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Refuses the audit rows of one subject and event type through a check constraint, as a failing
 * audit write does, until it is closed.
 *
 * <p>The constraint asks a function whether a marker table lists the row's subject and event type,
 * so every statement is fixed text and the pair is bound. Its objects carry fixed names, so one
 * refusal per trail is open at a time; open it outside a test transaction, so the request under
 * test sees the marker.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditRefusal implements AutoCloseable {

  /** The template the refusal was set up through and is removed through. */
  private final JdbcTemplate jdbc;

  /** The trail whose inserts are refused. */
  private final Trail trail;

  /**
   * Starts refusing the audit rows of a subject and event type.
   *
   * @param jdbc the test's JDBC template, outside a test transaction
   * @param trail the audit trail to refuse rows of
   * @param subject the subject whose rows are refused: the {@code subject_id} of an activity row,
   *     the {@code account_id} of a bank row
   * @param eventType the event type whose rows are refused
   * @return the refusal, lifted on close
   */
  public static @NotNull AuditRefusal refuse(
      @NotNull JdbcTemplate jdbc,
      @NotNull Trail trail,
      @NotNull UUID subject,
      @NotNull String eventType) {
    AuditRefusal refusal = new AuditRefusal(jdbc, trail);
    try {
      trail.setUp.forEach(jdbc::execute);
      jdbc.update(trail.mark, subject, eventType);
    } catch (RuntimeException e) {
      try {
        refusal.close();
      } catch (RuntimeException suppressed) {
        e.addSuppressed(suppressed);
      }
      throw e;
    }
    return refusal;
  }

  /** Lifts the refusal: drops the constraint, its function and the marker table. */
  @Override
  public void close() {
    trail.tearDown.forEach(jdbc::execute);
  }

  /** An audit trail whose inserts can be refused, with the fixed statements doing it. */
  @RequiredArgsConstructor
  public enum Trail {
    ACTIVITY(
        List.of(
            "CREATE TABLE refused_audit_event (subject_id uuid NOT NULL, event_type text NOT NULL)",
            "CREATE FUNCTION is_refused_audit_event(uuid, text) RETURNS boolean LANGUAGE sql STABLE"
                + " AS 'SELECT EXISTS (SELECT 1 FROM refused_audit_event r"
                + " WHERE r.subject_id = $1 AND r.event_type = $2)'",
            "ALTER TABLE audit_event ADD CONSTRAINT refused_audit_event"
                + " CHECK (NOT is_refused_audit_event(subject_id, event_type)) NOT VALID"),
        "INSERT INTO refused_audit_event (subject_id, event_type) VALUES (?, ?)",
        List.of(
            "ALTER TABLE audit_event DROP CONSTRAINT IF EXISTS refused_audit_event",
            "DROP FUNCTION IF EXISTS is_refused_audit_event(uuid, text)",
            "DROP TABLE IF EXISTS refused_audit_event")),
    BANK(
        List.of(
            "CREATE TABLE refused_bank_audit_event (account_id uuid NOT NULL,"
                + " event_type text NOT NULL)",
            "CREATE FUNCTION is_refused_bank_audit_event(uuid, text) RETURNS boolean LANGUAGE sql"
                + " STABLE AS 'SELECT EXISTS (SELECT 1 FROM refused_bank_audit_event r"
                + " WHERE r.account_id = $1 AND r.event_type = $2)'",
            "ALTER TABLE bank_audit_event ADD CONSTRAINT refused_bank_audit_event"
                + " CHECK (NOT is_refused_bank_audit_event(account_id, event_type)) NOT VALID"),
        "INSERT INTO refused_bank_audit_event (account_id, event_type) VALUES (?, ?)",
        List.of(
            "ALTER TABLE bank_audit_event DROP CONSTRAINT IF EXISTS refused_bank_audit_event",
            "DROP FUNCTION IF EXISTS is_refused_bank_audit_event(uuid, text)",
            "DROP TABLE IF EXISTS refused_bank_audit_event"));

    /** The statements creating the marker table, the function and the constraint, in order. */
    private final List<String> setUp;

    /** The insert marking a subject and event type as refused. */
    private final String mark;

    /** The statements removing the constraint, the function and the marker table, in order. */
    private final List<String> tearDown;
  }
}
