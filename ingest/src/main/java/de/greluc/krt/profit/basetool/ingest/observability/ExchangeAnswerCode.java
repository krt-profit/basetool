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

package de.greluc.krt.profit.basetool.ingest.observability;

import jakarta.servlet.http.HttpServletRequest;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The problem code an exchange answer carries, noted on the request by whoever refused it, so the
 * catalogue access metrics can tell refusals of the same status apart (REQ-CATX-014).
 */
public final class ExchangeAnswerCode {

  /** The request attribute the code is stored under. */
  public static final String ATTRIBUTE = ExchangeAnswerCode.class.getName();

  /** Not instantiable. */
  private ExchangeAnswerCode() {}

  /**
   * Notes the problem code of the request's answer, replacing an earlier one.
   *
   * @param request the request
   * @param code the problem code, such as {@code RATE_LIMITED}
   */
  public static void note(@NotNull HttpServletRequest request, @NotNull String code) {
    request.setAttribute(ATTRIBUTE, code);
  }

  /**
   * Returns the problem code noted on the request.
   *
   * @param request the request
   * @return the code, or {@code null} when no refusal noted one
   */
  public static @Nullable String of(@NotNull HttpServletRequest request) {
    return request.getAttribute(ATTRIBUTE) instanceof String code ? code : null;
  }
}
