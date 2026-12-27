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

package de.greluc.krt.profit.basetool.frontend.sharing.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;

/**
 * Frontend mirror of the backend {@code ShareLookupDto}: what a share code opens.
 *
 * @param kind the kind of share
 * @param code the code without hyphens, as a link to the share carries it
 */
@DtoMirror
public record ShareLookupDto(@BackendEnumAsString String kind, String code) {

  /**
   * Names the kind without the code (REQ-TRADE-089).
   *
   * @return the kind only
   */
  @Override
  public String toString() {
    return "ShareLookupDto[kind=" + kind + ", code=***]";
  }
}
