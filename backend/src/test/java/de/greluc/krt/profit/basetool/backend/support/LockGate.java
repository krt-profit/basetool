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

import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A trigger gate that parks the gated update of each of two rows behind a lock table of its own
 * lane, so a test decides when each of two concurrent writes may go on, until it is closed.
 *
 * <p>The two rows are listed with their lanes in a target table. The trigger looks the updated row
 * up there and takes a share lock on its lane's table, which waits while a control transaction
 * holds both lanes through {@link #holdLanes(Statement)}. Every statement is fixed text and the
 * rows are bound. The gate's objects carry fixed names, so one gate per kind is open at a time;
 * open it outside a test transaction, so the writers under test see the targets.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class LockGate implements AutoCloseable {

  /** The template the gate was set up through and is removed through. */
  private final JdbcTemplate jdbc;

  /** The kind of update the gate parks. */
  private final Kind kind;

  /**
   * Sets up a gate over two rows, the first in lane one and the second in lane two.
   *
   * @param jdbc the test's JDBC template, outside a test transaction
   * @param kind the kind of update to park
   * @param first the row whose gated update waits on lane one
   * @param second the row whose gated update waits on lane two
   * @return the gate, removed on close
   */
  public static @NotNull LockGate open(
      @NotNull JdbcTemplate jdbc, @NotNull Kind kind, @NotNull UUID first, @NotNull UUID second) {
    LockGate gate = new LockGate(jdbc, kind);
    try {
      kind.setUp.forEach(jdbc::execute);
      jdbc.update(kind.targets, first, second);
    } catch (RuntimeException e) {
      try {
        gate.close();
      } catch (RuntimeException suppressed) {
        e.addSuppressed(suppressed);
      }
      throw e;
    }
    return gate;
  }

  /**
   * Takes both lanes' tables exclusively, so every gated update waits until the control transaction
   * ends.
   *
   * @param control a statement of the control connection, inside its open transaction
   * @throws SQLException when the lock cannot be taken
   */
  public void holdLanes(@NotNull Statement control) throws SQLException {
    control.execute(kind.holdLanes);
  }

  /** Removes the gate: drops the trigger, its function and the lane and target tables. */
  @Override
  public void close() {
    kind.tearDown.forEach(jdbc::execute);
  }

  /** A kind of update a gate parks, with the fixed statements building and removing it. */
  @RequiredArgsConstructor
  public enum Kind {
    /** A job order's move to {@code COMPLETED}. */
    ORDER_COMPLETION(
        List.of(
            "CREATE TABLE order_completion_gate_target (id uuid PRIMARY KEY, lane integer NOT"
                + " NULL)",
            "CREATE TABLE order_completion_gate_first (id integer)",
            "CREATE TABLE order_completion_gate_second (id integer)",
            """
            CREATE FUNCTION order_completion_gate() RETURNS trigger LANGUAGE plpgsql AS $gate$
            DECLARE
              gated integer;
            BEGIN
              IF NEW.status = 'COMPLETED' AND OLD.status IS DISTINCT FROM NEW.status THEN
                SELECT t.lane INTO gated FROM order_completion_gate_target t WHERE t.id = NEW.id;
                IF gated = 1 THEN
                  LOCK TABLE order_completion_gate_first IN ACCESS SHARE MODE;
                ELSIF gated = 2 THEN
                  LOCK TABLE order_completion_gate_second IN ACCESS SHARE MODE;
                END IF;
              END IF;
              RETURN NEW;
            END;
            $gate$
            """,
            "CREATE TRIGGER order_completion_gate BEFORE UPDATE ON job_order"
                + " FOR EACH ROW EXECUTE FUNCTION order_completion_gate()"),
        "INSERT INTO order_completion_gate_target (id, lane) VALUES (?, 1), (?, 2)",
        "LOCK TABLE order_completion_gate_first, order_completion_gate_second"
            + " IN ACCESS EXCLUSIVE MODE",
        List.of(
            "DROP TRIGGER IF EXISTS order_completion_gate ON job_order",
            "DROP FUNCTION IF EXISTS order_completion_gate()",
            "DROP TABLE IF EXISTS order_completion_gate_first, order_completion_gate_second,"
                + " order_completion_gate_target")),

    /** A rise of a job-order line's delivered amount. */
    ITEM_DELIVERY(
        List.of(
            "CREATE TABLE item_delivery_gate_target (id uuid PRIMARY KEY, lane integer NOT NULL)",
            "CREATE TABLE item_delivery_gate_first (id integer)",
            "CREATE TABLE item_delivery_gate_second (id integer)",
            """
            CREATE FUNCTION item_delivery_gate() RETURNS trigger LANGUAGE plpgsql AS $gate$
            DECLARE
              gated integer;
            BEGIN
              IF NEW.delivered_amount > OLD.delivered_amount THEN
                SELECT t.lane INTO gated FROM item_delivery_gate_target t WHERE t.id = NEW.id;
                IF gated = 1 THEN
                  LOCK TABLE item_delivery_gate_first IN ACCESS SHARE MODE;
                ELSIF gated = 2 THEN
                  LOCK TABLE item_delivery_gate_second IN ACCESS SHARE MODE;
                END IF;
              END IF;
              RETURN NEW;
            END;
            $gate$
            """,
            "CREATE TRIGGER item_delivery_gate BEFORE UPDATE ON job_order_item"
                + " FOR EACH ROW EXECUTE FUNCTION item_delivery_gate()"),
        "INSERT INTO item_delivery_gate_target (id, lane) VALUES (?, 1), (?, 2)",
        "LOCK TABLE item_delivery_gate_first, item_delivery_gate_second IN ACCESS EXCLUSIVE MODE",
        List.of(
            "DROP TRIGGER IF EXISTS item_delivery_gate ON job_order_item",
            "DROP FUNCTION IF EXISTS item_delivery_gate()",
            "DROP TABLE IF EXISTS item_delivery_gate_first, item_delivery_gate_second,"
                + " item_delivery_gate_target"));

    /** The statements creating the tables, the function and the trigger, in order. */
    private final List<String> setUp;

    /** The insert binding the first and the second gated row to their lanes. */
    private final String targets;

    /** The statement taking both lanes' tables exclusively. */
    private final String holdLanes;

    /** The statements removing the trigger, the function and the tables, in order. */
    private final List<String> tearDown;
  }
}
