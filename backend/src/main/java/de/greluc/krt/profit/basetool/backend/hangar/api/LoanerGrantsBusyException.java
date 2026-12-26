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

package de.greluc.krt.profit.basetool.backend.hangar.api;

import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import java.io.Serial;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * Thrown when a write that can change a member's loaners does not get the loaner locks within its
 * bounded wait, because a catalogue trigger, a patch change or another write of the member holds
 * one (REQ-HANGAR-036, ADR-0421). The write's transaction rolls back, so nothing was written and a
 * retry is a fresh attempt.
 *
 * <p>Answers {@code 409} with code {@code HANGAR_LOANERS_BUSY} and a localized detail.
 */
public final class LoanerGrantsBusyException extends DomainProblem {

  @Serial private static final long serialVersionUID = 1L;

  /**
   * Creates the exception; the message is the i18n key of the localized detail.
   *
   * @param cause the lock wait that ran out, kept for the server log
   */
  public LoanerGrantsBusyException(@NotNull Throwable cause) {
    super("problem.hangar_loaners_busy.detail", cause);
  }

  /**
   * The status the refusal is answered with.
   *
   * @return {@code 409}
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return HangarProblemCode.HANGAR_LOANERS_BUSY.status();
  }

  /**
   * The stable code of the refusal.
   *
   * @return {@code HANGAR_LOANERS_BUSY}
   */
  @NotNull
  @Override
  public String code() {
    return HangarProblemCode.HANGAR_LOANERS_BUSY.code();
  }

  /**
   * The label the handler's log line names the refusal by.
   *
   * @return {@code "Loaner grants busy"}
   */
  @NotNull
  @Override
  public String logLabel() {
    return "Loaner grants busy";
  }
}
