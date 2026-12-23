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

package de.greluc.krt.profit.basetool.backend.loadout.api;

import de.greluc.krt.profit.basetool.backend.kernel.DomainProblem;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.HttpStatus;

/**
 * A loadout rule that refuses the request, carrying its {@link LoadoutProblemCode}; the status, the
 * RFC 7807 {@code code} and the localized detail follow from it.
 */
@Getter
public final class LoadoutRefusedException extends DomainProblem {

  /** The problem code the response carries. */
  private final LoadoutProblemCode problemCode;

  /**
   * Creates the refusal; the message is the i18n key of the localized detail.
   *
   * @param problemCode the code, which fixes the status and the detail
   */
  public LoadoutRefusedException(@NotNull LoadoutProblemCode problemCode) {
    super(problemCode.detailKey());
    this.problemCode = problemCode;
  }

  /**
   * The status the refusal is answered with.
   *
   * @return the status of the code
   */
  @NotNull
  @Override
  public HttpStatus status() {
    return problemCode.status();
  }

  /**
   * The stable code of the refusal.
   *
   * @return the wire value of the code
   */
  @NotNull
  @Override
  public String code() {
    return problemCode.code();
  }

  /**
   * The label the handler's log line names the refusal by.
   *
   * @return {@code "Loadout rule"}
   */
  @NotNull
  @Override
  public String logLabel() {
    return "Loadout rule";
  }
}
