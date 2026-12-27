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

package de.greluc.krt.profit.basetool.backend.patchchange.api;

import de.greluc.krt.profit.basetool.backend.kernel.CoreProblemCode;
import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import java.io.Serial;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * Refuses a write that needs the patch-change history's lock while a patch change is being
 * recorded, a phase ended or a label corrected (REQ-PATCH-064). Its transaction rolls back, so
 * nothing was stored or moved and a retry is a fresh attempt.
 *
 * <p>Answers {@code 409} with code {@code PESSIMISTIC_LOCK} and a localized detail.
 */
public final class PatchChangeHistoryBusyException extends DomainProblem {

  @Serial private static final long serialVersionUID = 1L;

  /** The i18n key of the localized detail. */
  private static final String DETAIL_KEY = "error.patch_change.history_busy";

  /** Creates the refusal of a write that does not wait for the lock. */
  public PatchChangeHistoryBusyException() {
    super(DETAIL_KEY);
  }

  /**
   * Creates the refusal of a write whose bounded wait for the lock ran out.
   *
   * @param cause the lock wait, kept for the server log
   */
  public PatchChangeHistoryBusyException(@NotNull Throwable cause) {
    super(DETAIL_KEY, cause);
  }

  /**
   * The status the refusal is answered with.
   *
   * @return {@code 409}
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return CoreProblemCode.PESSIMISTIC_LOCK.status();
  }

  /**
   * The stable code of the refusal.
   *
   * @return {@code PESSIMISTIC_LOCK}
   */
  @NotNull
  @Override
  public String code() {
    return CoreProblemCode.PESSIMISTIC_LOCK.code();
  }

  /**
   * The label the handler's log line names the refusal by.
   *
   * @return {@code "Patch-change history busy"}
   */
  @NotNull
  @Override
  public String logLabel() {
    return "Patch-change history busy";
  }
}
