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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** What a report is about; the constant's name stands in the audit row. */
@Getter
@RequiredArgsConstructor
enum LoadoutReportKind {

  /** A shared loadout (REQ-LOADOUT-041). */
  SHARE("share"),

  /** A value of the calculator (REQ-LCALC-009). */
  VALUE("value");

  /** The value of the metrics' {@code kind} label. */
  private final String label;
}
