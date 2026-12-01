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

import de.greluc.krt.profit.basetool.backend.kernel.ProblemCode;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * The problem codes of the hangar (REQ-API-019, ADR-0235).
 *
 * <p>The code string equals the constant's name.
 */
@RequiredArgsConstructor
public enum HangarProblemCode implements ProblemCode {

  /**
   * A write would change what a loaner does not take: its name, insurance, type, origin or pledge
   * data, or delete it (REQ-HANGAR-035).
   */
  HANGAR_LOANER_WRITE_REFUSED(HttpStatus.BAD_REQUEST),

  /**
   * A write that can change a member's loaners found the loaner-grants lock held by a catalogue
   * trigger for longer than it waits; nothing was written (REQ-HANGAR-036).
   */
  HANGAR_LOANERS_BUSY(HttpStatus.CONFLICT);

  /** The status the code is answered with. */
  private final HttpStatus status;

  /**
   * Returns the wire value, which is the constant's name.
   *
   * @return the code string
   */
  @NotNull
  @Override
  public String code() {
    return name();
  }

  /**
   * Returns the status the code is answered with.
   *
   * @return the HTTP status
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return status;
  }
}
