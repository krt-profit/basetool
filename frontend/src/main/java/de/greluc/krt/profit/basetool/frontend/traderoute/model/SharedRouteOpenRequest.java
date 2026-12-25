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

package de.greluc.krt.profit.basetool.frontend.traderoute.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;

/**
 * Frontend mirror of the backend {@code SharedRouteOpenRequest}: a share code to open. No rule
 * refuses its text, so that a malformed code costs a lookup and answers like an unknown one
 * (REQ-TRADE-090).
 *
 * @param code the code as the member typed or followed it
 */
@DtoMirror
public record SharedRouteOpenRequest(String code) {

  /**
   * Names the record without its code (REQ-TRADE-089).
   *
   * @return the type only
   */
  @Override
  public String toString() {
    return "SharedRouteOpenRequest[code=***]";
  }
}
