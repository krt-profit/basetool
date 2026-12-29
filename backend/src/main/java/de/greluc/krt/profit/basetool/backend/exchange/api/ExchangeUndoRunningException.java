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

package de.greluc.krt.profit.basetool.backend.exchange.api;

import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import java.io.Serial;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * Refuses a member's undo while another undo of the same member runs (REQ-XCH-022). The transaction
 * rolls back, so the refused undo changed nothing and cannot commit later.
 */
public final class ExchangeUndoRunningException extends DomainProblem {

  @Serial private static final long serialVersionUID = 1L;

  /**
   * Creates the exception; the message is the i18n key of the localized detail.
   *
   * @param cause the lock wait that ran out, kept for the server log
   */
  public ExchangeUndoRunningException(@NotNull Throwable cause) {
    super("problem.exchange_undo_running.detail", cause);
  }

  /**
   * The status the refusal is answered with.
   *
   * @return {@code 409}
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return ExchangeProblemCode.EXCHANGE_UNDO_RUNNING.status();
  }

  /**
   * The stable code of the refusal.
   *
   * @return {@code EXCHANGE_UNDO_RUNNING}
   */
  @NotNull
  @Override
  public String code() {
    return ExchangeProblemCode.EXCHANGE_UNDO_RUNNING.code();
  }

  /**
   * The label the handler's log line names the refusal by.
   *
   * @return {@code "Exchange undo running"}
   */
  @NotNull
  @Override
  public String logLabel() {
    return "Exchange undo running";
  }
}
